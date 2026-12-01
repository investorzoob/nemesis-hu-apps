package com.zubie.stingergauges;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

/** Customizable gauge grid. Edit mode: drag to move, drag the corner to resize, long-press for the gauge menu. */
public final class DashboardView extends View {
    public interface Listener { void onGaugeMenu(Layouts.Gauge g); void onEmptyLongPress(float fx, float fy); }
    static final int GRID = 16;
    static final float MIN_FRAC = 0.0625f;

    private final float d;
    private final GaugeRenderer renderer;
    public boolean editMode;
    public Listener listener;
    private Layouts.Gauge selected, touchG;
    private final Paint grid = new Paint(), sel = new Paint(Paint.ANTI_ALIAS_FLAG), outline = new Paint(Paint.ANTI_ALIAS_FLAG),
            handle = new Paint(Paint.ANTI_ALIAS_FLAG), hint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF px = new RectF(), start = new RectF();
    private final float[] spark = new float[20 * 20];
    private float downX, downY;
    private boolean moved, resizing;
    private final int slop;

    public DashboardView(Context c) {
        super(c);
        d = getResources().getDisplayMetrics().density;
        Jb4Renderer.loadFont(c);
        renderer = new GaugeRenderer(d);
        grid.setColor(0xFF1A2028);
        sel.setStyle(Paint.Style.STROKE); sel.setStrokeWidth(2.5f * d); sel.setColor(GaugeRenderer.ACCENT);
        sel.setPathEffect(new DashPathEffect(new float[] { 12 * d, 7 * d }, 0));
        outline.setStyle(Paint.Style.STROKE); outline.setStrokeWidth(1.5f * d); outline.setColor(0xFF4A5563);
        handle.setColor(GaugeRenderer.ACCENT);
        hint.setColor(GaugeRenderer.DIM); hint.setTextAlign(Paint.Align.CENTER); hint.setTextSize(18 * d);
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
    }

    public void setEditMode(boolean e) { editMode = e; selected = null; invalidate(); }

    private void toPx(RectF f, RectF out) { out.set(f.left * getWidth(), f.top * getHeight(), f.right * getWidth(), f.bottom * getHeight()); }

    @Override protected void onDraw(Canvas c) {
        Layouts.Layout l = Layouts.cur();
        boolean oem = Layouts.isOem(l);
        c.drawColor(oem ? 0xFF020304 : GaugeRenderer.BG);
        if (editMode) {
            for (int i = 1; i < GRID; i++) { float x = getWidth() * i / (float) GRID; c.drawLine(x, 0, x, getHeight(), grid); }
            for (int i = 1; i < 8; i++) { float y = getHeight() * i / 8f; c.drawLine(0, y, getWidth(), y, grid); }
        }
        if (l.gauges.isEmpty())
            c.drawText(editMode ? "Tap + Gauge, or long-press here, to add a gauge" : "Empty layout. Tap Edit to add gauges.", getWidth() / 2f, getHeight() / 2f, hint);
        for (Layouts.Gauge g : l.gauges) {
            toPx(g.r, px);
            int n = 0;
            if (g.style == Layouts.SPARK || g.style == Layouts.JB4_GRAPH) {
                int count = Hub.histCount;
                int want = Math.min(spark.length, Math.min(Hub.HIST, count));
                // last 20 s, downsampled to fit
                int span = Math.min(count, Hub.hz * 20);
                int step = Math.max(1, span / spark.length);
                for (int k = 0; k < want && k * step < span; k++) {
                    spark[k] = Hub.hist[g.ch][Hub.histIndex(count - span + k * step)];
                    n++;
                }
            }
            renderer.draw(c, g, px, Hub.now[g.ch], Hub.ok[g.ch], spark, n);
            if (editMode) {
                c.drawRect(px.left + 2 * d, px.top + 2 * d, px.right - 2 * d, px.bottom - 2 * d, g == selected ? sel : outline);
                float h = 30 * d;
                Path p = new Path();
                p.moveTo(px.right - 4 * d, px.bottom - 4 * d - h); p.lineTo(px.right - 4 * d, px.bottom - 4 * d); p.lineTo(px.right - 4 * d - h, px.bottom - 4 * d); p.close();
                c.drawPath(p, handle);
            }
        }
    }

    private Layouts.Gauge hit(float x, float y) {
        java.util.List<Layouts.Gauge> gs = Layouts.cur().gauges;
        for (int i = gs.size() - 1; i >= 0; i--) { toPx(gs.get(i).r, px); if (px.contains(x, y)) return gs.get(i); }
        return null;
    }

    private final Runnable longPress = new Runnable() { public void run() {
        if (moved || listener == null) return;
        if (touchG != null) listener.onGaugeMenu(touchG); else listener.onEmptyLongPress(downX / getWidth(), downY / getHeight());
        touchG = null;
    } };

    static float snap(float v) { return Math.round(v * GRID) / (float) GRID; }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (!editMode) return true;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX(); downY = e.getY(); moved = false;
                touchG = hit(downX, downY);
                selected = touchG;
                if (touchG != null) {
                    java.util.List<Layouts.Gauge> gs = Layouts.cur().gauges; gs.remove(touchG); gs.add(touchG);
                    start.set(touchG.r); toPx(touchG.r, px);
                    resizing = downX > px.right - 56 * d && downY > px.bottom - 56 * d;
                }
                postDelayed(longPress, ViewConfiguration.getLongPressTimeout());
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE:
                float dx = e.getX() - downX, dy = e.getY() - downY;
                if (!moved && (Math.abs(dx) > slop || Math.abs(dy) > slop)) { moved = true; removeCallbacks(longPress); }
                if (!moved || touchG == null) return true;
                float fx = dx / getWidth(), fy = dy / getHeight();
                RectF r = touchG.r;
                if (resizing) {
                    r.right = Math.max(start.left + MIN_FRAC, Math.min(1f, snap(start.right + fx)));
                    r.bottom = Math.max(start.top + MIN_FRAC * 2, Math.min(1f, snap(start.bottom + fy)));
                } else {
                    float w = start.width(), h = start.height();
                    float l = Math.max(0, Math.min(1 - w, snap(start.left + fx)));
                    float t = Math.max(0, Math.min(1 - h, snap(start.top + fy)));
                    r.set(l, t, l + w, t + h);
                }
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                removeCallbacks(longPress);
                if (moved) Layouts.save();
                return true;
        }
        return true;
    }
}
