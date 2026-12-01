package com.zubie.stingergauges;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** Small translucent padlock (and REC text while a log records) shown while the screen is touch-locked. */
final class LockIcon extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean icon = true;
    private String rec;
    private final float d;

    LockIcon(Context c) { super(c); d = c.getResources().getDisplayMetrics().density; }

    void set(boolean showIcon, String recText) {
        if (showIcon == icon && (recText == null ? rec == null : recText.equals(rec))) return;
        icon = showIcon; rec = recText;
        requestLayout(); invalidate();
    }

    @Override protected void onMeasure(int w, int h) {
        p.setTextSize(15 * d);
        float tw = rec != null ? p.measureText(rec) + 10 * d : 0;
        setMeasuredDimension((int) (tw + (icon ? 24 * d : 0) + 4 * d), (int) (30 * d));
    }

    @Override protected void onDraw(Canvas c) {
        float x = 2 * d;
        if (rec != null) {
            p.setStyle(Paint.Style.FILL); p.setColor(0xCCFF4D4D); p.setTextSize(15 * d);
            c.drawText(rec, x, 20 * d, p);
            x += p.measureText(rec) + 10 * d;
        }
        if (!icon) return;
        p.setColor(0x88FFFFFF);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2.2f * d);
        c.drawArc(new RectF(x + 5 * d, 4 * d, x + 17 * d, 18 * d), 180, 180, false, p);
        c.drawLine(x + 5 * d, 11 * d, x + 5 * d, 14 * d, p);
        c.drawLine(x + 17 * d, 11 * d, x + 17 * d, 14 * d, p);
        p.setStyle(Paint.Style.FILL);
        c.drawRoundRect(new RectF(x + 2 * d, 13 * d, x + 20 * d, 27 * d), 3 * d, 3 * d, p);
    }
}
