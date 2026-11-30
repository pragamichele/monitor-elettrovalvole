package it.elettronica.bobinamonitor;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

/** Barra del segnale magnetico rispetto alla soglia (1.0 = soglia di eccitazione). */
public class LevelMeterView extends View {
    private static final float MAX = 2.5f;
    private float level = 0, shown = 0, offRatio = 0.7f;
    private final float d;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();

    public LevelMeterView(Context c, AttributeSet a) {
        super(c, a);
        d = getResources().getDisplayMetrics().density;
    }

    public void setLevel(float l) { level = l; invalidate(); }
    public void setOffRatio(float o) { offRatio = o; }
    public void settle() { shown = level; }

    @Override
    protected void onMeasure(int w, int h) {
        setMeasuredDimension(MeasureSpec.getSize(w), (int) (54 * d));
    }

    @Override
    protected void onDraw(Canvas c) {
        shown += (level - shown) * 0.35f;
        float w = getWidth(), top = 20 * d, bh = 14 * d;
        float v = Math.min(shown, MAX) / MAX;

        t.setTextSize(12 * d);
        t.setColor(Color.rgb(138, 155, 168));
        t.setTextAlign(Paint.Align.LEFT);
        c.drawText("SEGNALE DI CAMPO", 0, 13 * d, t);
        t.setTextAlign(Paint.Align.RIGHT);
        t.setColor(Color.rgb(232, 238, 242));
        t.setFakeBoldText(true);
        c.drawText(shown >= 3f ? "oltre 3× la soglia" : String.format("%.0f%% della soglia", shown * 100), w, 13 * d, t);
        t.setFakeBoldText(false);

        p.setColor(Color.rgb(38, 51, 65));
        r.set(0, top, w, top + bh);
        c.drawRoundRect(r, bh, bh, p);

        int col = shown >= 1f ? Color.rgb(255, 77, 77) : shown >= offRatio ? Color.rgb(255, 179, 0) : Color.rgb(46, 204, 113);
        p.setColor(col);
        r.set(0, top, Math.max(bh, w * v), top + bh);
        c.drawRoundRect(r, bh, bh, p);

        // marcatore soglia
        float xs = w / MAX;
        p.setColor(Color.WHITE);
        c.drawRect(xs - 1.5f * d, top - 4 * d, xs + 1.5f * d, top + bh + 4 * d, p);
        t.setTextAlign(Paint.Align.CENTER);
        t.setTextSize(10 * d);
        t.setColor(Color.rgb(138, 155, 168));
        c.drawText("soglia", xs, top + bh + 12 * d, t);

        if (Math.abs(shown - level) > 0.005f) postInvalidateOnAnimation();
    }
}
