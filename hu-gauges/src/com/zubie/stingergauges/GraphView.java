package com.zubie.stingergauges;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Multi-channel time graph. Live mode reads Hub history (last N seconds); replay mode shows a
 * loaded CSV with drag-to-pan, pinch-to-zoom and a tap cursor that reads out every channel.
 */
public final class GraphView extends View {
    public static final int[] COLORS = { 0xFF3DA5FF, 0xFF4CD08A, 0xFFFF5A4E, 0xFFFFB347, 0xFFC37DFF, 0xFF4DE0E0, 0xFFF2F2F2 };
    private final float d;
    public final List<Integer> channels = new ArrayList<Integer>();
    public boolean live = true;
    public float liveSeconds = 30;
    // replay data
    public float[] rt;
    public float[][] rv;
    public List<Events.Ev> replayEvents = new ArrayList<Events.Ev>();
    private final Paint mk = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float viewStart, viewEnd, cursorT = Float.NaN;
    private final Paint axis = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG), txt = new Paint(Paint.ANTI_ALIAS_FLAG),
            cur = new Paint(Paint.ANTI_ALIAS_FLAG), bg = new Paint();
    private final Path path = new Path();
    private final ScaleGestureDetector scale;
    private float lastX;

    public GraphView(Context c) {
        super(c);
        d = getResources().getDisplayMetrics().density;
        axis.setColor(0xFF232B35); axis.setStrokeWidth(1);
        line.setStyle(Paint.Style.STROKE); line.setStrokeWidth(2.2f * d); line.setStrokeJoin(Paint.Join.ROUND);
        txt.setTextSize(15 * d); txt.setColor(GaugeRenderer.DIM);
        cur.setColor(0xAAFFFFFF); cur.setStrokeWidth(1.5f * d);
        bg.setColor(GaugeRenderer.CARD);
        scale = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector det) {
                if (live || rt == null) return false;
                float span = (viewEnd - viewStart) / det.getScaleFactor();
                float focus = viewStart + (viewEnd - viewStart) * det.getFocusX() / getWidth();
                span = Math.max(2f, Math.min(rt[rt.length - 1] - rt[0], span));
                viewStart = focus - span * det.getFocusX() / getWidth();
                viewEnd = viewStart + span;
                clampView();
                invalidate();
                return true;
            }
        });
    }

    /** Centre the replay view on t and put the cursor there. */
    public void jumpTo(float t) {
        if (live || rt == null || rt.length < 2) return;
        float span = viewEnd - viewStart;
        viewStart = t - span / 2; viewEnd = t + span / 2; clampView(); cursorT = t; invalidate();
    }

    public android.graphics.Bitmap toBitmap() {
        android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(Math.max(1, getWidth()), Math.max(1, getHeight()), android.graphics.Bitmap.Config.ARGB_8888);
        draw(new Canvas(b));
        return b;
    }

    public void setReplay(float[] t, float[][] v) {
        live = false; rt = t; rv = v;
        replayEvents = Events.scan(t, v);
        viewStart = t.length > 0 ? t[0] : 0;
        viewEnd = t.length > 0 ? t[t.length - 1] : 1;
        cursorT = Float.NaN;
        invalidate();
    }

    private void clampView() {
        float span = viewEnd - viewStart;
        if (viewStart < rt[0]) { viewStart = rt[0]; viewEnd = viewStart + span; }
        if (viewEnd > rt[rt.length - 1]) { viewEnd = rt[rt.length - 1]; viewStart = viewEnd - span; }
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (live || rt == null || rt.length < 2) return true;
        scale.onTouchEvent(e);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: lastX = e.getX(); cursorT = viewStart + (viewEnd - viewStart) * e.getX() / getWidth(); invalidate(); break;
            case MotionEvent.ACTION_MOVE:
                if (e.getPointerCount() == 1 && !scale.isInProgress()) {
                    float dt = -(e.getX() - lastX) / getWidth() * (viewEnd - viewStart);
                    viewStart += dt; viewEnd += dt; clampView(); lastX = e.getX(); invalidate();
                }
                break;
        }
        return true;
    }

    @Override protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        c.drawColor(GaugeRenderer.BG);
        float left = 12 * d, right = w - 12 * d, top = 44 * d, bottom = h - 26 * d;
        c.drawRect(left, top, right, bottom, bg);
        for (int i = 1; i < 4; i++) { float y = top + (bottom - top) * i / 4f; c.drawLine(left, y, right, y, axis); }
        float t0, t1;
        int count = Hub.histCount;
        if (live) { t1 = count > 0 ? Hub.histT[Hub.histIndex(count - 1)] : 0; t0 = t1 - liveSeconds; }
        else if (rt == null || rt.length < 2) { txt.setTextAlign(Paint.Align.CENTER); c.drawText("No log loaded", w / 2f, h / 2f, txt); txt.setTextAlign(Paint.Align.LEFT); return; }
        else { t0 = viewStart; t1 = viewEnd; }
        for (int i = 0; i <= 6; i++) {
            float x = left + (right - left) * i / 6f;
            c.drawLine(x, top, x, bottom, axis);
            float tt = t0 + (t1 - t0) * i / 6f;
            String s = live ? String.format(Locale.US, "-%.0fs", t1 - tt) : fmtTime(tt - rt[0]);
            txt.setTextAlign(i == 0 ? Paint.Align.LEFT : i == 6 ? Paint.Align.RIGHT : Paint.Align.CENTER);
            c.drawText(s, x, h - 6 * d, txt);
        }
        txt.setTextAlign(Paint.Align.LEFT);
        float lx = left;
        for (int k = 0; k < channels.size(); k++) {
            int ch = channels.get(k);
            int col = COLORS[k % COLORS.length];
            line.setColor(col);
            float lo = (float) Sig.MIN[ch], hi = (float) Sig.MAX[ch];
            if (ch == Sig.ODO || ch == Sig.TRIP) { lo = Float.MAX_VALUE; hi = -Float.MAX_VALUE; }
            // series bounds for odometer-like channels
            path.reset();
            boolean started = false;
            double cursorVal = Double.NaN;
            if (live) {
                int span = Math.min(count, (int) (liveSeconds * Hub.hz) + 2);
                if (lo == Float.MAX_VALUE) for (int i = count - span; i < count; i++) { float v = Hub.hist[ch][Hub.histIndex(i)]; if (!Float.isNaN(v)) { lo = Math.min(lo, v); hi = Math.max(hi, v); } }
                if (hi - lo < 1e-3) { hi = lo + 1; }
                for (int i = count - span; i < count; i++) {
                    if (i < 0) continue;
                    int idx = Hub.histIndex(i);
                    float v = Hub.hist[ch][idx];
                    if (Float.isNaN(v)) continue;
                    float x = left + (right - left) * (Hub.histT[idx] - t0) / (t1 - t0);
                    float y = bottom - (bottom - top) * (v - lo) / (hi - lo);
                    if (!started) { path.moveTo(x, y); started = true; } else path.lineTo(x, y);
                }
                cursorVal = Hub.now[ch];
            } else {
                int a = find(t0), b = Math.min(rt.length - 1, find(t1) + 1);
                if (lo == Float.MAX_VALUE) for (int i = a; i <= b; i++) { float v = rv[ch][i]; if (!Float.isNaN(v)) { lo = Math.min(lo, v); hi = Math.max(hi, v); } }
                if (lo == Float.MAX_VALUE) { lo = 0; hi = 1; }
                if (hi - lo < 1e-3) hi = lo + 1;
                int step = Math.max(1, (b - a) / (int) Math.max(1, (right - left)));
                for (int i = a; i <= b; i += step) {
                    float v = rv[ch][i];
                    if (Float.isNaN(v)) continue;
                    float x = left + (right - left) * (rt[i] - t0) / (t1 - t0);
                    float y = bottom - (bottom - top) * (v - lo) / (hi - lo);
                    if (!started) { path.moveTo(x, y); started = true; } else path.lineTo(x, y);
                }
                if (!Float.isNaN(cursorT)) cursorVal = rv[ch][find(cursorT)];
            }
            c.drawPath(path, line);
            txt.setColor(col);
            txt.setTextSize(17 * d);
            String lab = Sig.SHORT[ch] + " " + Sig.format(ch, cursorVal) + Sig.UNIT[ch];
            c.drawText(lab, lx, 28 * d, txt);
            lx += txt.measureText(lab) + 26 * d;
            txt.setTextSize(15 * d);
            txt.setColor(GaugeRenderer.DIM);
        }
        // issue markers
        List<Events.Ev> evs;
        if (live) { synchronized (Events.live) { evs = new ArrayList<Events.Ev>(Events.live); } } else evs = replayEvents;
        mk.setStrokeWidth(2f * d);
        for (Events.Ev e : evs) {
            if (e.t < t0 || e.t > t1) continue;
            float x = left + (right - left) * (e.t - t0) / (t1 - t0);
            int col = Events.color(e.type);
            mk.setColor((col & 0x00FFFFFF) | 0x90000000);
            c.drawLine(x, top, x, bottom, mk);
            mk.setColor(col);
            Path tri = new Path(); tri.moveTo(x - 8 * d, top); tri.lineTo(x + 8 * d, top); tri.lineTo(x, top + 12 * d); tri.close();
            c.drawPath(tri, mk);
        }
        if (!live && !Float.isNaN(cursorT)) {
            float x = left + (right - left) * (cursorT - t0) / (t1 - t0);
            c.drawLine(x, top, x, bottom, cur);
            txt.setTextAlign(Paint.Align.RIGHT);
            c.drawText(fmtTime(cursorT - rt[0]), right, 28 * d, txt);
            txt.setTextAlign(Paint.Align.LEFT);
        }
    }

    private int find(float t) {
        int lo = 0, hi = rt.length - 1;
        while (lo < hi) { int m = (lo + hi) >>> 1; if (rt[m] < t) lo = m + 1; else hi = m; }
        return lo;
    }

    static String fmtTime(float s) { int m = (int) (s / 60); return String.format(Locale.US, "%d:%04.1f", m, s - m * 60); }
}
