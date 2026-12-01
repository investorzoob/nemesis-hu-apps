package com.zubie.stingergauges;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Dyno sheet: wheel hp (solid) and torque (dashed) per run, crank estimate (thin), up to 4 runs overlaid. */
public final class DynoChartView extends View {
    static final int[] RUN_COL = { 0xFFE8262B, 0xFF5EC8FF, 0xFF4CD08A, 0xFFFFB347 };
    public List<DynoCurve> curves = new ArrayList<DynoCurve>();
    private final float d;
    private final Paint grid = new Paint(Paint.ANTI_ALIAS_FLAG), txt = new Paint(Paint.ANTI_ALIAS_FLAG), ln = new Paint(Paint.ANTI_ALIAS_FLAG), bg = new Paint();
    private final Path path = new Path();
    private final DashPathEffect dash;

    public DynoChartView(Context c) {
        super(c);
        d = getResources().getDisplayMetrics().density;
        grid.setColor(0xFF232B35); grid.setStrokeWidth(1);
        txt.setColor(GaugeRenderer.DIM); txt.setTextSize(14 * d);
        ln.setStyle(Paint.Style.STROKE); ln.setStrokeJoin(Paint.Join.ROUND); ln.setStrokeCap(Paint.Cap.ROUND);
        bg.setColor(GaugeRenderer.CARD);
        dash = new DashPathEffect(new float[] { 10 * d, 7 * d }, 0);
    }

    public Bitmap toBitmap(int w, int h) {
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        draw(c, w, h);
        return b;
    }

    @Override protected void onDraw(Canvas c) { draw(c, getWidth(), getHeight()); }

    private void draw(Canvas c, int w, int h) {
        c.drawColor(GaugeRenderer.BG);
        float left = 58 * d, right = w - 58 * d, top = 52 * d, bottom = h - 34 * d;
        c.drawRect(left, top, right, bottom, bg);
        if (curves.isEmpty()) {
            txt.setTextAlign(Paint.Align.CENTER); txt.setTextSize(18 * d);
            c.drawText("No runs selected. Arm and do a pull, or tick saved runs on the left.", w / 2f, h / 2f, txt);
            txt.setTextSize(14 * d); txt.setTextAlign(Paint.Align.LEFT);
            return;
        }
        boolean rpm = curves.get(0).rpmAxis;
        boolean anyTq = false;
        float x0 = Float.MAX_VALUE, x1 = -Float.MAX_VALUE, yMax = 50;
        for (DynoCurve cv : curves) for (int i = 0; i < cv.x.length; i++) {
            x0 = Math.min(x0, cv.x[i]); x1 = Math.max(x1, cv.x[i]);
            yMax = Math.max(yMax, DynoCfg.showCrank ? cv.chp[i] : cv.whp[i]);
            if (!Float.isNaN(cv.wtq[i])) { anyTq = true; yMax = Math.max(yMax, DynoCfg.showCrank ? cv.ctq[i] : cv.wtq[i]); }
        }
        float xs = rpm ? 500 : 10;
        x0 = (float) Math.floor(x0 / xs) * xs; x1 = (float) Math.ceil(x1 / xs) * xs; if (x1 <= x0) x1 = x0 + xs;
        float ys = yMax > 300 ? 50 : 25;
        yMax = (float) Math.ceil(yMax * 1.05 / ys) * ys;
        // grid + axes labels
        txt.setTextAlign(Paint.Align.CENTER);
        for (float x = x0; x <= x1 + 0.1f; x += xs) {
            float px = left + (right - left) * (x - x0) / (x1 - x0);
            c.drawLine(px, top, px, bottom, grid);
            c.drawText(rpm ? String.format(Locale.US, "%.1f", x / 1000) : String.format(Locale.US, "%.0f", x), px, bottom + 18 * d, txt);
        }
        c.drawText(rpm ? "engine rpm × 1000 (from speed + gear)" : "speed, mph (enter the gear to get rpm and torque)", (left + right) / 2, h - 2 * d, txt);
        for (float y = 0; y <= yMax + 0.1f; y += ys) {
            float py = bottom - (bottom - top) * y / yMax;
            c.drawLine(left, py, right, py, grid);
            txt.setTextAlign(Paint.Align.RIGHT); c.drawText(String.format(Locale.US, "%.0f", y), left - 6 * d, py + 5 * d, txt);
            if (anyTq) { txt.setTextAlign(Paint.Align.LEFT); c.drawText(String.format(Locale.US, "%.0f", y), right + 6 * d, py + 5 * d, txt); }
        }
        txt.setTextAlign(Paint.Align.LEFT);
        c.drawText("hp", 8 * d, top - 8 * d, txt);
        if (anyTq) { txt.setTextAlign(Paint.Align.RIGHT); c.drawText("lb-ft", w - 8 * d, top - 8 * d, txt); txt.setTextAlign(Paint.Align.LEFT); }
        // curves + legend
        float lx = left;
        for (int k = 0; k < curves.size(); k++) {
            DynoCurve cv = curves.get(k);
            int col = RUN_COL[k % RUN_COL.length];
            series(c, cv.x, cv.whp, x0, x1, yMax, left, right, top, bottom, col, 3f * d, false);
            if (anyTq) series(c, cv.x, cv.wtq, x0, x1, yMax, left, right, top, bottom, col, 2.4f * d, true);
            if (DynoCfg.showCrank) {
                int faint = (col & 0x00FFFFFF) | 0x70000000;
                series(c, cv.x, cv.chp, x0, x1, yMax, left, right, top, bottom, faint, 1.6f * d, false);
                if (anyTq) series(c, cv.x, cv.ctq, x0, x1, yMax, left, right, top, bottom, faint, 1.4f * d, true);
            }
            String lab = cv.run.name + String.format(Locale.US, ":  %.0f whp @ %.0f%s", cv.peakWhp, cv.peakWhpX, rpm ? " rpm" : " mph")
                    + (Float.isNaN(cv.peakTq) ? "" : String.format(Locale.US, "  ·  %.0f lb-ft @ %.0f", cv.peakTq, cv.peakTqX))
                    + (DynoCfg.showCrank ? String.format(Locale.US, "  (≈%.0f crank)", cv.peakWhp / (1 - DynoCfg.lossPct / 100f)) : "");
            txt.setColor(col); txt.setTextSize(15 * d);
            if (lx + txt.measureText(lab) > right && k > 0) lx = left; // wrap rarely needed
            c.drawText(lab, lx, 20 * d + (k >= 2 ? 20 * d : 0), txt);
            lx = (k == 1) ? left : lx + txt.measureText(lab) + 28 * d;
            txt.setColor(GaugeRenderer.DIM); txt.setTextSize(14 * d);
        }
        txt.setTextAlign(Paint.Align.RIGHT);
        c.drawText(String.format(Locale.US, "physics method · %s · solid = hp, dashed = torque", DynoCfg.sae ? "SAE J1349 corrected" : "uncorrected"), right, bottom - 8 * d, txt);
        txt.setTextAlign(Paint.Align.LEFT);
    }

    private void series(Canvas c, float[] x, float[] y, float x0, float x1, float yMax, float l, float r, float t, float b, int col, float w, boolean dashed) {
        path.reset(); boolean started = false;
        for (int i = 0; i < x.length; i++) {
            if (Float.isNaN(y[i])) { started = false; continue; }
            float px = l + (r - l) * (x[i] - x0) / (x1 - x0), py = b - (b - t) * Math.min(1f, y[i] / yMax);
            if (!started) { path.moveTo(px, py); started = true; } else path.lineTo(px, py);
        }
        ln.setColor(col); ln.setStrokeWidth(w); ln.setPathEffect(dashed ? dash : null);
        c.drawPath(path, ln);
        ln.setPathEffect(null);
    }
}
