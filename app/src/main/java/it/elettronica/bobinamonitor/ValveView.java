package it.elettronica.bobinamonitor;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.View;

/**
 * Elettrovalvola disegnata in sezione: connettore, bobina (avvolgimenti in sezione),
 * molla, nucleo mobile (plunger), corpo valvola e tubo con il fluido.
 * Disegnata in un sistema virtuale 360x250 scalato alla dimensione della vista.
 */
public class ValveView extends View {

    public enum State { IDLE, CALIBRATING, OFF, ON, MOTION }

    private static final float VW = 360f, VH = 250f;

    private State state = State.IDLE;
    private boolean normallyOpen = false;   // NC (default) / NA
    private float intensity = 0f;           // 0..1+ segnale di campo (punteggio)
    private float open = 0f;                // 0 = otturatore giù, 1 = otturatore su (animato)
    private float glow = 0f;                // 0..1 bobina eccitata (animato)
    private float flow = 0f;                // 0..1 riempimento uscita (animato)

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF r = new RectF();

    public ValveView(Context c, AttributeSet a) {
        super(c, a);
        stroke.setStyle(Paint.Style.STROKE);
        text.setTextAlign(Paint.Align.CENTER);
        text.setFakeBoldText(true);
    }

    private boolean lastOn = false;
    public void setState(State s) {
        if (s == State.ON) lastOn = true;
        else if (s == State.OFF || s == State.IDLE || s == State.CALIBRATING) lastOn = false;
        state = s; invalidate();
    }
    private boolean isOn() { return state == State.ON || (state == State.MOTION && lastOn); }
    public void setIntensity(float i) { intensity = i; }
    public void setNormallyOpen(boolean no) { normallyOpen = no; invalidate(); }

    /** Per anteprime/test: porta le animazioni a fine corsa. */
    public void settle() {
        boolean on = isOn();
        boolean passes = on != normallyOpen;
        open = passes ? 1 : 0;
        glow = on ? 1 : 0;
        flow = passes ? 1 : 0;
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec);
        setMeasuredDimension(w, (int) (w * VH / VW));
    }

    @Override
    protected void onDraw(Canvas c) {
        float t = (SystemClock.uptimeMillis() % 100000) / 1000f;
        boolean on = isOn();
        boolean passes = on != normallyOpen;          // il fluido passa?
        open += ((passes ? 1 : 0) - open) * 0.22f;   // nucleo su = passaggio aperto
        glow += ((on ? 1 : 0) - glow) * 0.15f;
        flow += ((passes ? 1 : 0) - flow) * 0.06f;

        float s = Math.min(getWidth() / VW, getHeight() / VH);
        c.save();
        c.translate((getWidth() - VW * s) / 2f, (getHeight() - VH * s) / 2f);
        c.scale(s, s);

        drawFieldLines(c, t);
        drawPipe(c, t);
        drawBody(c);
        drawPlungerAndSpring(c);
        drawCoil(c, t);
        drawConnector(c, t);
        if (state == State.CALIBRATING) drawScan(c, t);
        if (state == State.IDLE) drawQuestion(c);

        c.restore();
        postInvalidateOnAnimation();
    }

    // ---------- Linee di campo magnetico ----------
    private void drawFieldLines(Canvas c, float t) {
        float a = Math.max(glow, Math.min(1f, intensity) * 0.45f);
        if (state == State.IDLE || state == State.CALIBRATING) a = 0;
        if (a < 0.02f) return;
        stroke.setStrokeWidth(2.2f);
        stroke.setPathEffect(new DashPathEffect(new float[]{10, 8}, -t * 40));
        for (int i = 0; i < 3; i++) {
            float rx = 90 + i * 26, ry = 52 + i * 14;
            stroke.setColor(Color.argb((int) (255 * a * (1f - i * 0.25f)), 255, 179, 0));
            r.set(180 - rx, 92 - ry, 180 + rx, 92 + ry);
            c.drawOval(r, stroke);
        }
        stroke.setPathEffect(null);
        text.setTextSize(11);
        text.setColor(Color.argb((int) (255 * a), 255, 179, 0));
        c.drawText("campo B", 300, 30, text);
    }

    // ---------- Tubo e fluido ----------
    private void drawPipe(Canvas c, float t) {
        // parete
        p.setShader(new LinearGradient(0, 165, 0, 207, Color.rgb(120, 136, 148), Color.rgb(60, 72, 82), Shader.TileMode.CLAMP));
        r.set(8, 165, 352, 207);
        c.drawRoundRect(r, 6, 6, p);
        p.setShader(null);
        // canale interno
        p.setColor(Color.rgb(10, 15, 20));
        c.drawRect(8, 174, 352, 198, p);

        int fluid = Color.rgb(41, 182, 246);
        // ingresso: sempre in pressione
        p.setColor(fluid);
        c.drawRect(8, 174, 168, 198, p);
        // uscita: si riempie quando la valvola è aperta
        if (flow > 0.01f) {
            p.setColor(Color.argb((int) (255 * Math.min(1, flow * 1.3f)), 41, 182, 246));
            c.drawRect(192, 174, 192 + 160 * flow, 198, p);
            p.setColor(fluid);
            c.drawRect(168, 174, 192, 198, p);
        }
        // bolle/strisce in movimento quando scorre
        p.setColor(Color.argb((int) (170 * flow), 200, 240, 255));
        float off = (t * 70) % 40;
        c.save();
        c.clipRect(8, 174, 352, 198);
        for (float x = 8 - 40 + off; x < 352; x += 40) {
            if (x > 192 + 160 * flow) break;
            r.set(x, 182, x + 16, 188);
            c.drawRoundRect(r, 3, 3, p);
        }
        c.restore();
        // frecce e scritte
        text.setTextSize(12);
        text.setColor(Color.rgb(138, 155, 168));
        c.drawText("INGRESSO →", 62, 228, text);
        c.drawText(flow > 0.5f ? "USCITA →" : "USCITA ✕", 300, 228, text);
        text.setTextSize(13);
        text.setColor(flow > 0.5f ? Color.rgb(41, 182, 246) : Color.rgb(138, 155, 168));
        c.drawText(flow > 0.5f ? "FLUIDO PASSA" : "FLUIDO BLOCCATO", 180, 246, text);
    }

    // ---------- Corpo valvola ----------
    private void drawBody(Canvas c) {
        p.setShader(new LinearGradient(130, 0, 230, 0,
                new int[]{Color.rgb(98, 112, 122), Color.rgb(160, 174, 184), Color.rgb(98, 112, 122)}, null, Shader.TileMode.CLAMP));
        r.set(132, 140, 228, 215);
        c.drawRoundRect(r, 10, 10, p);
        p.setShader(null);
        // canale che attraversa il corpo
        p.setColor(Color.rgb(10, 15, 20));
        c.drawRect(132, 174, 228, 198, p);
        p.setColor(Color.rgb(41, 182, 246));
        c.drawRect(132, 174, 168, 198, p);
        if (flow > 0.01f) {
            p.setColor(Color.argb((int) (255 * Math.min(1, flow * 1.5f)), 41, 182, 246));
            c.drawRect(168, 174, 228, 198, p);
        }
        // tubo guida del nucleo (canotto)
        p.setColor(Color.argb(140, 170, 184, 194));
        c.drawRect(160, 56, 200, 174, p);
    }

    // ---------- Nucleo mobile e molla ----------
    private void drawPlungerAndSpring(Canvas c) {
        // NC: eccitata -> nucleo su (apre). NA: a riposo su, eccitata -> giù (chiude).
        float closedTop = 128, liftedTop = 96;
        float top = closedTop + (liftedTop - closedTop) * open;
        float plH = 70;

        // molla tra tappo del canotto (y 58) e testa del nucleo
        stroke.setColor(Color.rgb(200, 210, 218));
        stroke.setStrokeWidth(2.2f);
        path.reset();
        float y0 = 58, y1 = top, n = 7;
        path.moveTo(180, y0);
        for (int i = 1; i <= n * 2; i++) {
            float y = y0 + (y1 - y0) * i / (n * 2);
            path.lineTo(i % 2 == 0 ? 180 : (i % 4 == 1 ? 170 : 190), y);
        }
        c.drawPath(path, stroke);

        // nucleo
        p.setShader(new LinearGradient(166, 0, 194, 0,
                new int[]{Color.rgb(90, 100, 110), Color.rgb(210, 220, 228), Color.rgb(90, 100, 110)}, null, Shader.TileMode.CLAMP));
        r.set(166, top, 194, top + plH);
        c.drawRoundRect(r, 4, 4, p);
        p.setShader(null);
        // otturatore in gomma
        p.setColor(Color.rgb(25, 25, 25));
        c.drawRect(166, top + plH - 6, 194, top + plH, p);
    }

    // ---------- Bobina in sezione ----------
    private void drawCoil(Canvas c, float t) {
        // giogo/carcassa
        stroke.setColor(Color.rgb(84, 98, 110));
        stroke.setStrokeWidth(5);
        r.set(108, 46, 252, 142);
        c.drawRoundRect(r, 8, 8, stroke);

        int copper = blend(Color.rgb(184, 105, 42), Color.rgb(255, 120, 60), glow);
        // due semisezioni dell'avvolgimento, a sinistra e a destra del canotto
        for (int side = 0; side < 2; side++) {
            float x0 = side == 0 ? 114 : 204, x1 = side == 0 ? 156 : 246;
            p.setColor(copper);
            r.set(x0, 52, x1, 136);
            c.drawRoundRect(r, 4, 4, p);
            // spire in sezione: ● corrente uscente (sx), ✕ entrante (dx)
            for (float yy = 60; yy < 132; yy += 12) {
                for (float xx = x0 + 7; xx < x1 - 3; xx += 11) {
                    p.setColor(blend(Color.rgb(120, 62, 20), Color.rgb(255, 220, 120), glow));
                    c.drawCircle(xx, yy, 4.2f, p);
                    if (glow > 0.3f) {
                        int mark = Color.argb((int) (255 * glow), 60, 20, 0);
                        if (side == 0) { p.setColor(mark); c.drawCircle(xx, yy, 1.4f, p); }
                        else {
                            stroke.setColor(mark); stroke.setStrokeWidth(1.2f);
                            c.drawLine(xx - 2.2f, yy - 2.2f, xx + 2.2f, yy + 2.2f, stroke);
                            c.drawLine(xx - 2.2f, yy + 2.2f, xx + 2.2f, yy - 2.2f, stroke);
                        }
                    }
                }
            }
        }
        // alone quando eccitata
        if (glow > 0.02f) {
            float pulse = 0.75f + 0.25f * (float) Math.sin(t * 6);
            stroke.setColor(Color.argb((int) (120 * glow * pulse), 255, 77, 77));
            stroke.setStrokeWidth(8);
            r.set(102, 40, 258, 148);
            c.drawRoundRect(r, 12, 12, stroke);
        }
        text.setTextSize(11);
        text.setColor(Color.rgb(138, 155, 168));
        c.drawText("BOBINA", 62, 98, text);
        stroke.setColor(Color.rgb(84, 98, 110)); stroke.setStrokeWidth(1);
        c.drawLine(82, 95, 106, 95, stroke);
        c.drawText("NUCLEO", 300, 128, text);
        c.drawLine(278, 125, 196, 125, stroke);
    }

    // ---------- Connettore e cavi ----------
    private void drawConnector(Canvas c, float t) {
        int wireOff = Color.rgb(90, 100, 110);
        int wireOn = Color.rgb(255, 77, 77);
        stroke.setStrokeWidth(4);
        stroke.setColor(blend(wireOff, wireOn, glow));
        c.drawLine(166, 18, 166, 2, stroke);
        stroke.setColor(blend(wireOff, Color.rgb(80, 140, 255), glow));
        c.drawLine(194, 18, 194, 2, stroke);
        p.setColor(Color.rgb(45, 56, 66));
        r.set(150, 14, 210, 46);
        c.drawRoundRect(r, 5, 5, p);
        text.setTextSize(10);
        text.setColor(Color.rgb(170, 180, 190));
        c.drawText("+", 166, 34, text);
        c.drawText("−", 194, 34, text);
        // fulmine quando alimentata
        if (glow > 0.05f) {
            p.setColor(Color.argb((int) (255 * glow), 255, 179, 0));
            path.reset();
            path.moveTo(232, 6); path.lineTo(220, 24); path.lineTo(228, 24);
            path.lineTo(222, 40); path.lineTo(238, 18); path.lineTo(230, 18); path.close();
            c.drawPath(path, p);
        }
    }

    private void drawScan(Canvas c, float t) {
        float y = 46 + ((t * 60) % 100);
        p.setShader(new LinearGradient(0, y - 12, 0, y, Color.argb(0, 255, 179, 0), Color.argb(150, 255, 179, 0), Shader.TileMode.CLAMP));
        c.drawRect(104, y - 12, 256, y, p);
        p.setShader(null);
    }

    private void drawQuestion(Canvas c) {
        p.setColor(Color.argb(110, 14, 19, 24));
        c.drawRect(0, 0, VW, VH, p);
    }

    private static int blend(int a, int b, float f) {
        f = Math.max(0, Math.min(1, f));
        return Color.rgb(
                (int) (Color.red(a) + (Color.red(b) - Color.red(a)) * f),
                (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * f),
                (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * f));
    }
}
