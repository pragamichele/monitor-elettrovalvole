package it.elettronica.bobinamonitor;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

/** Slider grande per la sensibilità (0..100) con fumetto del valore e scala Bassa/Alta. */
public class SensitivitySlider extends View {
    public interface Listener { void onChange(int value); }

    private int value = 50;
    private Listener listener;
    private boolean dragging = false;
    private final float d;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();

    public SensitivitySlider(Context c, AttributeSet a) {
        super(c, a);
        d = getResources().getDisplayMetrics().density;
        t.setTextAlign(Paint.Align.CENTER);
    }

    public void setListener(Listener l) { listener = l; }
    public int getValue() { return value; }
    public void setValue(int v) { value = Math.max(0, Math.min(100, v)); invalidate(); if (listener != null) listener.onChange(value); }

    @Override
    protected void onMeasure(int w, int h) {
        setMeasuredDimension(MeasureSpec.getSize(w), (int) (92 * d));
    }

    private float left() { return 22 * d; }
    private float right() { return getWidth() - 22 * d; }

    @Override
    protected void onDraw(Canvas c) {
        float l = left(), rr = right(), cy = 52 * d, th = 10 * d;
        float x = l + (rr - l) * value / 100f;

        // binario
        p.setShader(null);
        p.setColor(Color.rgb(38, 51, 65));
        r.set(l, cy - th / 2, rr, cy + th / 2);
        c.drawRoundRect(r, th, th, p);
        // parte attiva
        p.setShader(new LinearGradient(l, 0, rr, 0, Color.rgb(46, 204, 113), Color.rgb(255, 77, 77), Shader.TileMode.CLAMP));
        r.set(l, cy - th / 2, x, cy + th / 2);
        c.drawRoundRect(r, th, th, p);
        p.setShader(null);

        // tacche
        p.setColor(Color.rgb(138, 155, 168));
        for (int i = 0; i <= 10; i++) {
            float tx = l + (rr - l) * i / 10f;
            float hh = (i % 5 == 0 ? 7 : 4) * d;
            c.drawRect(tx - 0.6f * d, cy + th / 2 + 5 * d, tx + 0.6f * d, cy + th / 2 + 5 * d + hh, p);
        }

        // cursore
        float rad = (dragging ? 16 : 14) * d;
        p.setColor(Color.argb(60, 255, 179, 0));
        c.drawCircle(x, cy, rad + 6 * d, p);
        p.setColor(Color.rgb(255, 179, 0));
        c.drawCircle(x, cy, rad, p);
        p.setColor(Color.WHITE);
        c.drawCircle(x, cy, rad * 0.45f, p);

        // fumetto valore
        t.setTextSize(15 * d);
        t.setFakeBoldText(true);
        t.setColor(Color.rgb(232, 238, 242));
        c.drawText(value + "%", Math.max(l + 16 * d, Math.min(rr - 16 * d, x)), 22 * d, t);

        // etichette
        t.setFakeBoldText(false);
        t.setTextSize(12 * d);
        t.setColor(Color.rgb(138, 155, 168));
        t.setTextAlign(Paint.Align.LEFT);
        c.drawText("BASSA · ignora disturbi", l - 8 * d, 88 * d, t);
        t.setTextAlign(Paint.Align.RIGHT);
        c.drawText("ALTA · bobine lontane", rr + 8 * d, 88 * d, t);
        t.setTextAlign(Paint.Align.CENTER);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                getParent().requestDisallowInterceptTouchEvent(true);
                dragging = true;
            case MotionEvent.ACTION_MOVE:
                float f = (e.getX() - left()) / (right() - left());
                int v = Math.round(Math.max(0, Math.min(1, f)) * 100);
                if (v != value) setValue(v);
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                getParent().requestDisallowInterceptTouchEvent(false);
                invalidate();
                return true;
        }
        return super.onTouchEvent(e);
    }
}
