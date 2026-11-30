package it.elettronica.bobinamonitor;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;
import android.text.Html;
import android.view.View;
import android.view.WindowManager;
import android.widget.CheckBox;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Monitor Elettrovalvole — Praga Michele Fablab.
 *
 * Rileva l'eccitazione della bobina di un'elettrovalvola con il magnetometro del telefono.
 * Funziona con la sola calibrazione a valvola spenta; "Impara ON" è facoltativo.
 *
 * Canali (finestre di 0,5 s, aggiornate ogni 100 ms):
 *  - DC: spostamento del campo medio dalla baseline (bobine in continua)
 *  - AC: RMS delle oscillazioni del campo (bobine in alternata, ronzio 50 Hz)
 * Punteggio = max(DC/sogliaDC, AC/sogliaAC); >= 1 → ECCITATA.
 * Il giroscopio sospende la decisione quando il telefono si muove (evita falsi allarmi).
 */
public class MainActivity extends Activity implements SensorEventListener {

    private static final long WINDOW_NS = 500_000_000L;
    private static final long UPDATE_MS = 100;
    private static final long CAL_MS = 3000;
    private static final float OFF_RATIO = 0.7f;
    private static final int DEBOUNCE = 2;
    private static final int BUF = 8192;
    private static final float GYRO_MOTION = 0.15f;      // rad/s
    private static final long MOTION_HOLD_MS = 800;

    private final float[] bx = new float[BUF], by = new float[BUF], bz = new float[BUF];
    private final long[] bt = new long[BUF];
    private int bHead = 0, bCount = 0;
    private final Object lock = new Object();
    private volatile long lastMotion = 0;

    private enum Mode { IDLE, CAL_OFF, CAL_ON, RUN }
    private Mode mode = Mode.IDLE;
    private long calStart;
    private final List<float[]> calWin = new ArrayList<>();
    private boolean calDisturbed = false;
    private float baseX, baseY, baseZ, acBase;
    private float dcThr = 2f, acThr = 0.3f, dcThrDefault, acThrDefault;
    private boolean learned = false;
    private float sensFactor = 1f;

    private boolean coilOn = false;
    private int pendingCount = 0;
    private long stateSince = SystemClock.elapsedRealtime();
    private long totalOnMs = 0, lastOnMs = 0;
    private int cycles = 0;
    private int suspectCount = 0;
    private final List<String> csv = new ArrayList<>();
    private final List<String> logLines = new ArrayList<>();

    private SensorManager sm;
    private Sensor mag, gyro;
    private HandlerThread sensorThread;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private ToneGenerator tone;
    private Vibrator vibrator;

    private TextView txtStato, txtSotto, txtTimer, txtSens, txtLog, txtAvviso;
    private TextView valDc, valAc, valB, valHz, valCicli, valTot, valUltima, segNC, segNA;
    private ValveView valve;
    private LevelMeterView meter;
    private GraphView graph;
    private SensitivitySlider slider;
    private CheckBox chkVibra, chkSuono;
    private boolean normallyOpen = false;

    private final SimpleDateFormat fmt = new SimpleDateFormat("HH:mm:ss", Locale.ITALY);
    private final SimpleDateFormat fmtCsv = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.ITALY);

    static final int C_GREY = Color.rgb(55, 71, 79), C_ON = Color.rgb(229, 57, 53),
            C_OFF = Color.rgb(39, 174, 96), C_WARN = Color.rgb(230, 126, 34), C_CAL = Color.rgb(41, 128, 185);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        txtStato = findViewById(R.id.txtStato);
        txtSotto = findViewById(R.id.txtSottoStato);
        txtTimer = findViewById(R.id.txtTimer);
        txtSens = findViewById(R.id.txtSens);
        txtLog = findViewById(R.id.txtLog);
        txtAvviso = findViewById(R.id.txtAvviso);
        valDc = findViewById(R.id.valDc);
        valAc = findViewById(R.id.valAc);
        valB = findViewById(R.id.valB);
        valHz = findViewById(R.id.valHz);
        valCicli = findViewById(R.id.valCicli);
        valTot = findViewById(R.id.valTot);
        valUltima = findViewById(R.id.valUltima);
        segNC = findViewById(R.id.segNC);
        segNA = findViewById(R.id.segNA);
        valve = findViewById(R.id.valve);
        meter = findViewById(R.id.meter);
        meter.setOffRatio(OFF_RATIO);
        graph = findViewById(R.id.graph);
        graph.setOffRatio(OFF_RATIO);
        slider = findViewById(R.id.slider);
        chkVibra = findViewById(R.id.chkVibra);
        chkSuono = findViewById(R.id.chkSuono);

        findViewById(R.id.btnCalibra).setOnClickListener(v -> startCalibration(Mode.CAL_OFF));
        findViewById(R.id.btnImpara).setOnClickListener(v -> {
            if (mode == Mode.IDLE) { txtSotto.setText("Prima calibra a valvola spenta."); return; }
            startCalibration(Mode.CAL_ON);
        });
        findViewById(R.id.btnAzzera).setOnClickListener(v -> resetLog());
        findViewById(R.id.btnCondividi).setOnClickListener(v -> shareCsv());
        findViewById(R.id.btnInfo).setOnClickListener(v -> showInfo());
        segNC.setOnClickListener(v -> setValveType(false));
        segNA.setOnClickListener(v -> setValveType(true));

        slider.setListener(this::updateSens);
        updateSens(slider.getValue());

        sm = (SensorManager) getSystemService(Context.SENSOR_SERVICE);
        // Non calibrato: senza compensazione hard-iron che "cancellerebbe" il campo della bobina
        mag = sm.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD_UNCALIBRATED);
        if (mag == null) mag = sm.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD);
        gyro = sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            vibrator = ((VibratorManager) getSystemService(Context.VIBRATOR_MANAGER_SERVICE)).getDefaultVibrator();
        } else {
            vibrator = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
        }
        try { tone = new ToneGenerator(AudioManager.STREAM_NOTIFICATION, 90); } catch (RuntimeException e) { tone = null; }

        csv.add("data_ora;evento;durata_stato_precedente_ms;dc_uT;ac_uT;punteggio");
        setPill("DA CALIBRARE", C_GREY);
        valve.setState(ValveView.State.IDLE);
        if (mag == null) {
            setPill("NESSUN MAGNETOMETRO", C_GREY);
            txtSotto.setText("Questo telefono non ha un magnetometro.");
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (mag == null) return;
        sensorThread = new HandlerThread("sensori");
        sensorThread.start();
        Handler h = new Handler(sensorThread.getLooper());
        sm.registerListener(this, mag, 0, h);   // 0 = massima frequenza disponibile
        if (gyro != null) sm.registerListener(this, gyro, SensorManager.SENSOR_DELAY_GAME, h);
        ui.post(tick);
    }

    @Override
    protected void onPause() {
        super.onPause();
        ui.removeCallbacks(tick);
        if (mag != null) sm.unregisterListener(this);
        if (sensorThread != null) { sensorThread.quitSafely(); sensorThread = null; }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (tone != null) tone.release();
    }

    // ================= Sensori =================

    @Override
    public void onSensorChanged(SensorEvent e) {
        if (e.sensor.getType() == Sensor.TYPE_GYROSCOPE) {
            float w = (float) Math.sqrt(e.values[0] * e.values[0] + e.values[1] * e.values[1] + e.values[2] * e.values[2]);
            if (w > GYRO_MOTION) lastMotion = SystemClock.elapsedRealtime();
            return;
        }
        synchronized (lock) {
            bx[bHead] = e.values[0];
            by[bHead] = e.values[1];
            bz[bHead] = e.values[2];
            bt[bHead] = e.timestamp;
            bHead = (bHead + 1) % BUF;
            if (bCount < BUF) bCount++;
        }
    }

    @Override public void onAccuracyChanged(Sensor s, int a) {}

    /** {media x, y, z, AC rms, n, Hz} sull'ultima finestra. */
    private float[] analyzeWindow() {
        synchronized (lock) {
            if (bCount < 4) return null;
            int last = (bHead - 1 + BUF) % BUF;
            long tEnd = bt[last], tFirst = tEnd;
            double sx = 0, sy = 0, sz = 0;
            int n = 0;
            for (int i = 0; i < bCount; i++) {
                int idx = (last - i + BUF) % BUF;
                if (tEnd - bt[idx] > WINDOW_NS) break;
                sx += bx[idx]; sy += by[idx]; sz += bz[idx];
                tFirst = bt[idx];
                n++;
            }
            if (n < 4) return null;
            double mx = sx / n, my = sy / n, mz = sz / n, v = 0;
            for (int i = 0; i < n; i++) {
                int idx = (last - i + BUF) % BUF;
                double dx = bx[idx] - mx, dy = by[idx] - my, dz = bz[idx] - mz;
                v += dx * dx + dy * dy + dz * dz;
            }
            double hz = tEnd > tFirst ? (n - 1) * 1e9 / (tEnd - tFirst) : 0;
            return new float[]{(float) mx, (float) my, (float) mz, (float) Math.sqrt(v / n), n, (float) hz};
        }
    }

    // ================= Ciclo principale =================

    private final Runnable tick = new Runnable() {
        @Override public void run() { process(); ui.postDelayed(this, UPDATE_MS); }
    };

    private boolean moving() { return SystemClock.elapsedRealtime() - lastMotion < MOTION_HOLD_MS; }

    private void process() {
        float[] w = analyzeWindow();
        if (w == null) return;
        float mx = w[0], my = w[1], mz = w[2], ac = w[3], hz = w[5];
        float mod = (float) Math.sqrt(mx * mx + my * my + mz * mz);
        valB.setText(String.format(Locale.ITALY, "%.1f µT", mod));
        valHz.setText(String.format(Locale.ITALY, "%.0f Hz", hz));
        boolean lowRate = hz > 0 && hz < 120;
        txtAvviso.setVisibility(lowRate ? View.VISIBLE : View.GONE);
        if (lowRate) txtAvviso.setText("⚠ Campionamento basso: il ronzio delle bobine in alternata potrebbe essere rilevato male.");

        if (mode == Mode.CAL_OFF || mode == Mode.CAL_ON) {
            if (moving()) calDisturbed = true;
            calWin.add(new float[]{mx, my, mz, ac});
            long left = CAL_MS - (SystemClock.elapsedRealtime() - calStart);
            txtTimer.setText(String.format(Locale.ITALY, "%.1f s", Math.max(0, left) / 1000f));
            if (left <= 0) finishCalibration();
            return;
        }
        if (mode != Mode.RUN) return;

        float ddx = mx - baseX, ddy = my - baseY, ddz = mz - baseZ;
        float dc = (float) Math.sqrt(ddx * ddx + ddy * ddy + ddz * ddz);
        float acEx = Math.max(0, ac - acBase);
        float sDc = dc / (dcThr * sensFactor);
        float sAc = acEx / (acThr * sensFactor);
        float score = Math.max(sDc, sAc);
        valDc.setText(String.format(Locale.ITALY, "%.2f µT", dc));
        valAc.setText(String.format(Locale.ITALY, "%.3f µT", acEx));

        boolean mov = moving();
        if (!mov) {
            boolean want = coilOn ? score >= OFF_RATIO : score >= 1f;
            if (want != coilOn) {
                if (++pendingCount >= DEBOUNCE) { setCoil(want, dc, ac, score); pendingCount = 0; }
            } else pendingCount = 0;

            // Inseguimento lento della deriva, solo a bobina sicuramente spenta
            if (!coilOn && score < 0.3f) {
                float a = 0.002f;
                baseX += a * (mx - baseX); baseY += a * (my - baseY); baseZ += a * (mz - baseZ);
                acBase += a * (ac - acBase);
            }
            // Eccitazione "infinita" con solo il canale DC: probabile telefono spostato
            suspectCount = (coilOn && sDc >= 1 && sAc < 0.5f && SystemClock.elapsedRealtime() - stateSince > 120_000) ? suspectCount + 1 : 0;
        } else {
            pendingCount = 0;
        }

        valve.setIntensity(score);
        meter.setLevel(score);
        graph.add(score, coilOn);
        refreshStatus(mov);
        updateStats();
    }

    private void refreshStatus(boolean mov) {
        if (mov) {
            setPill("IN MOVIMENTO", C_WARN);
            valve.setState(ValveView.State.MOTION);
            txtSotto.setText("Tieni fermo il telefono: la misura è sospesa mentre si muove.");
            return;
        }
        valve.setState(coilOn ? ValveView.State.ON : ValveView.State.OFF);
        if (coilOn) {
            setPill("ECCITATA", C_ON);
            txtSotto.setText(normallyOpen
                    ? "Bobina alimentata · campo rilevato · valvola NA chiusa"
                    : "Bobina alimentata · campo rilevato · valvola NC aperta");
        } else {
            setPill("A RIPOSO", C_OFF);
            txtSotto.setText(normallyOpen
                    ? "Bobina non alimentata · valvola NA aperta"
                    : "Bobina non alimentata · valvola NC chiusa");
        }
        if (suspectCount > 0) txtSotto.append("\nEccitata da oltre 2 min solo sul canale DC: se hai spostato il telefono, ricalibra.");
    }

    private void setPill(String s, int color) {
        txtStato.setText(s);
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(999);
        g.setColor(color);
        txtStato.setBackground(g);
    }

    // ================= Calibrazione =================

    private void startCalibration(Mode m) {
        mode = m;
        calWin.clear();
        calDisturbed = false;
        calStart = SystemClock.elapsedRealtime();
        setPill(m == Mode.CAL_OFF ? "CALIBRAZIONE" : "APPRENDIMENTO", C_CAL);
        valve.setState(ValveView.State.CALIBRATING);
        txtSotto.setText(m == Mode.CAL_OFF
                ? "Valvola SPENTA · tieni fermo il telefono sulla bobina…"
                : "Alimenta la bobina e tieni fermo il telefono…");
    }

    private void finishCalibration() {
        int n = calWin.size();
        if (n < 5) { startCalibration(mode); return; }
        double mx = 0, my = 0, mz = 0, mac = 0;
        for (float[] c : calWin) { mx += c[0]; my += c[1]; mz += c[2]; mac += c[3]; }
        mx /= n; my /= n; mz /= n; mac /= n;
        double vdc = 0, vac = 0;
        for (float[] c : calWin) {
            double dx = c[0] - mx, dy = c[1] - my, dz = c[2] - mz;
            vdc += dx * dx + dy * dy + dz * dz;
            vac += (c[3] - mac) * (c[3] - mac);
        }
        float dcNoise = (float) Math.sqrt(vdc / n), acNoise = (float) Math.sqrt(vac / n);
        String msg;

        if (mode == Mode.CAL_OFF) {
            baseX = (float) mx; baseY = (float) my; baseZ = (float) mz;
            acBase = (float) mac;
            // Soglie solo dal rumore a riposo: bastano per lavorare senza "Impara ON".
            // Una bobina accesa a pochi cm produce di solito decine/centinaia di µT.
            dcThrDefault = Math.max(1.2f, 6f * dcNoise);
            acThrDefault = Math.max(0.15f, 6f * acNoise + 0.1f * acBase);
            dcThr = dcThrDefault;
            acThr = acThrDefault;
            learned = false;
            msg = String.format(Locale.ITALY, "Pronto. Rumore a riposo %.2f µT. Puoi alimentare la valvola.", dcNoise);
        } else {
            double dx = mx - baseX, dy = my - baseY, dz = mz - baseZ;
            float dcOn = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
            float acOn = (float) (mac - acBase);
            boolean ok = false;
            if (dcOn > 2f * dcThrDefault) { dcThr = dcOn * 0.5f; ok = true; } else dcThr = dcThrDefault;
            if (acOn > 2f * acThrDefault) { acThr = acOn * 0.5f; ok = true; } else acThr = acThrDefault;
            learned = ok;
            msg = ok ? String.format(Locale.ITALY, "Soglie adattate (ON: %.1f µT DC, %.2f µT AC).", dcOn, acOn)
                     : "Segnale debole: avvicina il telefono al centro della bobina o alza la sensibilità.";
        }
        if (calDisturbed) msg = "⚠ Il telefono si è mosso durante la calibrazione: ripetila. " + msg;
        mode = Mode.RUN;
        coilOn = false;
        pendingCount = 0;
        stateSince = SystemClock.elapsedRealtime();
        graph.clear();
        txtTimer.setText("");
        refreshStatus(false);
        txtSotto.setText(msg);
    }

    private void updateSens(int p) {
        // 0% → soglie x4 (poco sensibile) · 50% → x1 · 100% → x0,25 (molto sensibile)
        sensFactor = (float) Math.pow(2, (50 - p) / 25.0);
        txtSens.setText(String.format(Locale.ITALY, "soglia ×%.2f", sensFactor));
    }

    private void setValveType(boolean no) {
        normallyOpen = no;
        valve.setNormallyOpen(no);
        segNC.setBackgroundResource(no ? 0 : R.drawable.seg_on);
        segNA.setBackgroundResource(no ? R.drawable.seg_on : 0);
        segNC.setTextColor(no ? getColor(R.color.muted) : getColor(R.color.text));
        segNA.setTextColor(no ? getColor(R.color.text) : getColor(R.color.muted));
        if (mode == Mode.RUN) refreshStatus(false);
    }

    // ================= Eventi =================

    private void setCoil(boolean on, float dc, float ac, float score) {
        long now = SystemClock.elapsedRealtime();
        long dur = now - stateSince;
        if (coilOn && !on) { totalOnMs += dur; lastOnMs = dur; }
        if (on) cycles++;
        coilOn = on;
        stateSince = now;

        Date d = new Date();
        String line = on
                ? "<font color='#FF4D4D'>●</font> " + fmt.format(d) + "  <b>ECCITATA</b>"
                : "<font color='#2ECC71'>●</font> " + fmt.format(d) + "  a riposo  <font color='#8A9BA8'>(ON per " + fmtDur(dur) + ")</font>";
        logLines.add(0, line);
        if (logLines.size() > 40) logLines.remove(logLines.size() - 1);
        txtLog.setText(Html.fromHtml(String.join("<br>", logLines), Html.FROM_HTML_MODE_LEGACY));
        txtLog.setTextColor(getColor(R.color.text));
        csv.add(String.format(Locale.ITALY, "%s;%s;%d;%.3f;%.4f;%.3f",
                fmtCsv.format(d), on ? "ON" : "OFF", dur, dc, ac, score));
        feedback(on);
    }

    private void feedback(boolean on) {
        if (chkVibra.isChecked() && vibrator != null && vibrator.hasVibrator()) {
            if (on) vibrator.vibrate(VibrationEffect.createWaveform(new long[]{0, 80, 60, 80}, -1));
            else vibrator.vibrate(VibrationEffect.createOneShot(250, VibrationEffect.DEFAULT_AMPLITUDE));
        }
        if (chkSuono.isChecked() && tone != null) {
            tone.startTone(on ? ToneGenerator.TONE_PROP_BEEP2 : ToneGenerator.TONE_PROP_ACK, 150);
        }
    }

    private void updateStats() {
        long cur = SystemClock.elapsedRealtime() - stateSince;
        txtTimer.setText("da " + fmtDur(cur));
        valCicli.setText(String.valueOf(cycles));
        valTot.setText(fmtDur(totalOnMs + (coilOn ? cur : 0)));
        valUltima.setText(lastOnMs > 0 ? fmtDur(lastOnMs) : "—");
    }

    static String fmtDur(long ms) {
        if (ms < 1000) return ms + " ms";
        if (ms < 60_000) return String.format(Locale.ITALY, "%.1f s", ms / 1000f);
        long s = ms / 1000;
        if (s < 3600) return String.format(Locale.ITALY, "%d:%02d min", s / 60, s % 60);
        return String.format(Locale.ITALY, "%d:%02d:%02d h", s / 3600, (s / 60) % 60, s % 60);
    }

    private void resetLog() {
        logLines.clear();
        txtLog.setText("Nessun evento ancora.");
        txtLog.setTextColor(getColor(R.color.muted));
        String header = csv.get(0);
        csv.clear();
        csv.add(header);
        cycles = 0; totalOnMs = 0; lastOnMs = 0;
        stateSince = SystemClock.elapsedRealtime();
    }

    private void shareCsv() {
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("text/plain");
        i.putExtra(Intent.EXTRA_SUBJECT, "Log elettrovalvola " + fmtCsv.format(new Date()));
        i.putExtra(Intent.EXTRA_TEXT, String.join("\n", csv) + "\n\nMonitor Elettrovalvole - Praga Michele Fablab");
        startActivity(Intent.createChooser(i, "Esporta registro CSV"));
    }

    private void showInfo() {
        String html = "<b>Monitor Elettrovalvole v2.0</b><br>Progettato da <b>Praga Michele Fablab</b><br><br>"
                + "<b>Caratteristiche</b><br>"
                + "• Rileva se la bobina di un'elettrovalvola è eccitata, senza contatto e senza cavi<br>"
                + "• Funziona con bobine in continua (12/24 Vdc) e in alternata (24/230 Vac)<br>"
                + "• Basta la calibrazione a valvola spenta; «Impara ON» è facoltativo<br>"
                + "• Slider di sensibilità e isteresi contro i falsi scatti<br>"
                + "• Misura sospesa automaticamente se il telefono si muove (giroscopio)<br>"
                + "• Vibrazione e segnale acustico a ogni commutazione<br>"
                + "• Contatore eccitazioni, tempi ON e registro esportabile in CSV<br><br>"
                + "<b>Come si usa</b><br>"
                + "1. Appoggia il telefono sulla bobina, con la valvola spenta<br>"
                + "2. Premi CALIBRA e non muovere il telefono per 3 s<br>"
                + "3. Da qui ogni eccitazione viene segnalata<br>"
                + "Se non rileva: avvicina il telefono al centro della bobina o alza la sensibilità.";
        new AlertDialog.Builder(this)
                .setTitle("Informazioni")
                .setMessage(Html.fromHtml(html, Html.FROM_HTML_MODE_LEGACY))
                .setPositiveButton("OK", null)
                .show();
    }
}
