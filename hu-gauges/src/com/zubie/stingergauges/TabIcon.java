package com.zubie.stingergauges;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/** Line icons for the bottom tab bar, in the style of OBD Gauges' bottom icon bar (drawn, no image assets). */
final class TabIcon extends Drawable {
    static final int DASH = 0, GRAPH = 1, TIMER = 2, DYNO = 3, LOGS = 4, SELF = 5, SETTINGS = 6;
    private final int kind, size;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF o = new RectF();

    TabIcon(int kind, int sizePx) {
        this.kind = kind; size = sizePx;
        p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND);
        setBounds(0, 0, sizePx, sizePx);
    }
    void setColor(int c) { p.setColor(c); invalidateSelf(); }

    @Override public int getIntrinsicWidth() { return size; }
    @Override public int getIntrinsicHeight() { return size; }

    @Override public void draw(Canvas c) {
        float s = getBounds().width(), x0 = getBounds().left, y0 = getBounds().top;
        c.save(); c.translate(x0, y0);
        float u = s / 24f;
        p.setStrokeWidth(1.8f * u); p.setStyle(Paint.Style.STROKE);
        path.reset();
        switch (kind) {
            case DASH:
                o.set(3 * u, 4 * u, 21 * u, 22 * u); c.drawArc(o, 150, 240, false, p);
                c.drawLine(12 * u, 13 * u, 16.5f * u, 8 * u, p);
                p.setStyle(Paint.Style.FILL); c.drawCircle(12 * u, 13 * u, 1.6f * u, p); break;
            case GRAPH:
                c.drawLine(3 * u, 3 * u, 3 * u, 21 * u, p); c.drawLine(3 * u, 21 * u, 21 * u, 21 * u, p);
                path.moveTo(6 * u, 17 * u); path.lineTo(10 * u, 11 * u); path.lineTo(14 * u, 14 * u); path.lineTo(20 * u, 5 * u); c.drawPath(path, p); break;
            case TIMER:
                c.drawCircle(12 * u, 13.5f * u, 8 * u, p); c.drawLine(10 * u, 2.5f * u, 14 * u, 2.5f * u, p);
                c.drawLine(12 * u, 2.5f * u, 12 * u, 5.5f * u, p); c.drawLine(12 * u, 13.5f * u, 12 * u, 9 * u, p); c.drawLine(18.5f * u, 6 * u, 20 * u, 4.5f * u, p); break;
            case DYNO:
                c.drawLine(3 * u, 21 * u, 21 * u, 21 * u, p);
                c.drawRect(5 * u, 13 * u, 8 * u, 21 * u, p); c.drawRect(10.5f * u, 8 * u, 13.5f * u, 21 * u, p); c.drawRect(16 * u, 3 * u, 19 * u, 21 * u, p); break;
            case LOGS:
                path.moveTo(5 * u, 2.5f * u); path.lineTo(15 * u, 2.5f * u); path.lineTo(19 * u, 6.5f * u); path.lineTo(19 * u, 21.5f * u); path.lineTo(5 * u, 21.5f * u); path.close(); c.drawPath(path, p);
                for (int i = 0; i < 3; i++) c.drawLine(8 * u, (10 + i * 3.5f) * u, 16 * u, (10 + i * 3.5f) * u, p); break;
            case SELF:
                path.moveTo(12 * u, 2.5f * u); path.lineTo(22 * u, 20.5f * u); path.lineTo(2 * u, 20.5f * u); path.close(); c.drawPath(path, p);
                c.drawLine(12 * u, 9 * u, 12 * u, 14.5f * u, p); p.setStyle(Paint.Style.FILL); c.drawCircle(12 * u, 17.5f * u, 1.2f * u, p); break;
            default: // settings gear
                c.drawCircle(12 * u, 12 * u, 3.2f * u, p);
                c.drawCircle(12 * u, 12 * u, 7 * u, p);
                for (int i = 0; i < 8; i++) {
                    double a = Math.toRadians(i * 45);
                    c.drawLine(12 * u + 7 * u * (float) Math.cos(a), 12 * u + 7 * u * (float) Math.sin(a), 12 * u + 9.8f * u * (float) Math.cos(a), 12 * u + 9.8f * u * (float) Math.sin(a), p);
                }
        }
        c.restore();
    }
    @Override public void setAlpha(int a) { p.setAlpha(a); }
    @Override public void setColorFilter(ColorFilter cf) { p.setColorFilter(cf); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
