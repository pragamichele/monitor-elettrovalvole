package it.elettronica.bobinamonitor;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;

/** Storico degli ultimi 30 s: segnale, soglia e fasce rosse quando la bobina era eccitata. */
public class GraphView extends View {
    private static final int N = 300;               // 30 s a 10 aggiornamenti/s
    private final float[] score = new float[N];
    private final boolean[] on = new boolean[N];
    private int head = 0, count = 0;
    private float offRatio = 0.7f;
    private final float d;

    private final Paint pLine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pThr = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pGrid = new Paint();
    private final Paint pOn = new Paint();
    private final Paint pText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path(), fill = new Path();

    public GraphView(Context c, AttributeSet a) {
        super(c, a);
        d = getResources().getDisplayMetrics().density;
        pLine.setColor(Color.rgb(41, 182, 246));
        pLine.setStrokeWidth(2.5f * d);
        pLine.setStyle(Paint.Style.STROKE);
        pLine.setStrokeJoin(Paint.Join.ROUND);
        pThr.setColor(Color.rgb(255, 179, 0));
        pThr.setStrokeWidth(1.5f * d);
        pThr.setStyle(Paint.Style.STROKE);
        pThr.setPathEffect(new DashPathEffect(new float[]{8 * d, 6 * d}, 0));
        pGrid.setColor(Color.rgb(32, 43, 54));
        pGrid.setStrokeWidth(1);
        pOn.setColor(Color.argb(55, 255, 77, 77));
        pText.setColor(Color.rgb(138, 155, 168));
        pText.setTextSize(10 * d);
    }

    public void setOffRatio(float r) { offRatio = r; }

    public void add(float s, boolean isOn) {
        score[head] = s;
        on[head] = isOn;
        head = (head + 1) % N;
        if (count < N) count++;
        invalidate();
    }

    public void clear() { count = 0; head = 0; invalidate(); }

    @Override
    protected void onMeasure(int w, int h) {
        setMeasuredDimension(MeasureSpec.getSize(w), (int) (150 * d));
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight() - 16 * d;
        float max = 2f;
        for (int i = 0; i < count; i++) max = Math.max(max, score[(head - count + i + N) % N] * 1.1f);
        max = Math.min(max, 10f);
        float dx = w / (N - 1);

        for (int i = 1; i < 4; i++) c.drawLine(0, h * i / 4f, w, h * i / 4f, pGrid);
        for (int i = 1; i < 6; i++) c.drawLine(w * i / 6f, 0, w * i / 6f, h, pGrid);

        for (int i = 0; i < count; i++) {
            int idx = (head - count + i + N) % N;
            if (on[idx]) {
                float x = (N - count + i) * dx;
                c.drawRect(x, 0, x + dx + 1, h, pOn);
            }
        }

        path.reset(); fill.reset();
        float x0 = (N - count) * dx;
        for (int i = 0; i < count; i++) {
            int idx = (head - count + i + N) % N;
            float x = (N - count + i) * dx;
            float y = h - Math.min(score[idx], max) / max * h;
            if (i == 0) { path.moveTo(x, y); fill.moveTo(x, h); fill.lineTo(x, y); }
            else { path.lineTo(x, y); fill.lineTo(x, y); }
        }
        if (count > 1) {
            fill.lineTo((N - 1) * dx, h); fill.lineTo(x0, h); fill.close();
            pFill.setShader(new LinearGradient(0, 0, 0, h, Color.argb(110, 41, 182, 246), Color.argb(0, 41, 182, 246), Shader.TileMode.CLAMP));
            c.drawPath(fill, pFill);
            c.drawPath(path, pLine);
        }

        float yOn = h - (1f / max) * h;
        c.drawLine(0, yOn, w, yOn, pThr);
        pText.setColor(Color.rgb(255, 179, 0));
        pText.setTextAlign(Paint.Align.LEFT);
        c.drawText("soglia eccitazione", 4 * d, yOn - 4 * d, pText);

        pText.setColor(Color.rgb(138, 155, 168));
        c.drawText("−30 s", 0, h + 13 * d, pText);
        pText.setTextAlign(Paint.Align.CENTER);
        c.drawText("−15 s", w / 2, h + 13 * d, pText);
        pText.setTextAlign(Paint.Align.RIGHT);
        c.drawText("ora", w, h + 13 * d, pText);
        if (count == 0) {
            pText.setTextAlign(Paint.Align.CENTER);
            pText.setTextSize(13 * d);
            c.drawText("Il grafico parte dopo la calibrazione", w / 2, h / 2, pText);
            pText.setTextSize(10 * d);
        }
    }
}
