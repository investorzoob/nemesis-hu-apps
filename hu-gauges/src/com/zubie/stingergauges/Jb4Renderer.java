package com.zubie.stingergauges;

import android.content.Context;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.Typeface;

import java.util.Locale;

/**
 * The JB4 gauge style preset from OBD Gauges v1.0.5 (GaugeRenderer.kt drawJb4Dial / drawJb4Graph), ported to Java:
 * dark graph tiles with a light rounded border, and 240° dials with a coloured arc, silver bezel, zone ring, glowing blue hub,
 * slim needle, label + value lower right and a segmented bar. Font: Quantico Bold Italic (SIL OFL), same as the phone app.
 */
final class Jb4Renderer {
    static final String[] LABEL = { "Speed", "Pedal", "Brake", "Steer", "Accel_G", "Lat_G", "Gear", "P-Brake", "Mode",
            "Odo", "Temp_Out", "12V", "Trip", "WHP", "GPS" };
    private static Typeface font = Typeface.create(Typeface.DEFAULT, Typeface.BOLD_ITALIC);
    static void loadFont(Context c) {
        try { font = Typeface.createFromAsset(c.getAssets(), "fonts/Quantico-BoldItalic.ttf"); } catch (Throwable ignored) { }
    }
    static Typeface font() { return font; }

    private final float d;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), stroke = new Paint(Paint.ANTI_ALIAS_FLAG),
            text = new Paint(Paint.ANTI_ALIAS_FLAG), glow = new Paint(Paint.ANTI_ALIAS_FLAG), shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF tmp = new RectF();
    private final Path path = new Path(), line = new Path();

    Jb4Renderer(float density) {
        d = density;
        stroke.setStyle(Paint.Style.STROKE); glow.setStyle(Paint.Style.STROKE);
        shadow.setColor(0x99000000);
    }

    private static int dim(int col, int a) { return (col & 0x00FFFFFF) | (a << 24); }
    private static int blend(int a, int b, float t) {
        int r = ch(a, b, 16, t), g = ch(a, b, 8, t), bl = ch(a, b, 0, t);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }
    private static int ch(int a, int b, int s, float t) { return Math.max(0, Math.min(255, (int) (((a >> s) & 255) * (1 - t) + ((b >> s) & 255) * t))); }
    private static float clamp01(double x) { return (float) Math.max(0, Math.min(1, x)); }

    private void txt(float size, int col, Paint.Align a) { text.setTypeface(font); text.setTextSize(size); text.setColor(col); text.setTextAlign(a); text.setFakeBoldText(false); }
    private void fit(String s, float maxW, float maxH) { text.setTextSize(maxH); float w = text.measureText(s); if (w > maxW && w > 0) text.setTextSize(maxH * maxW / w); }

    static String fmtShort(double x) {
        double a = Math.abs(x);
        if (a >= 10000) return String.format(Locale.US, "%.0fk", x / 1000);
        if (a >= 100 || x == Math.rint(x)) return String.format(Locale.US, "%.0f", x);
        if (a >= 10) return String.format(Locale.US, "%.0f", x);
        return String.format(Locale.US, "%.1f", x);
    }

    /** Warning (red) > zone colour > fixed colour > default green. */
    private static int color(Layouts.Gauge g, double v) {
        int z = g.zoneColor(v);
        if (z != 0) return z;
        return g.color != 0 ? g.color : Layouts.GREEN;
    }

    private static String unitLabel(int ch) {
        String u = Sig.UNIT[ch];
        return u == null || u.length() == 0 || u.equals("°") ? "" : u.toUpperCase(Locale.US);
    }

    void graph(Canvas c, Layouts.Gauge g, RectF r, double v, float[] spark, int n) {
        float pad = 3 * d;
        RectF t = new RectF(r.left + pad, r.top + pad, r.right - pad, r.bottom - pad);
        float rad = Math.min(9 * d, Math.min(t.width(), t.height()) * 0.08f);
        fill.setStyle(Paint.Style.FILL);
        fill.setShader(new LinearGradient(0, t.top, 0, t.bottom, 0xFF1C1F24, 0xFF121418, Shader.TileMode.CLAMP));
        c.drawRoundRect(t, rad, rad, fill); fill.setShader(null);
        stroke.setStrokeCap(Paint.Cap.BUTT); stroke.setStrokeJoin(Paint.Join.ROUND);
        stroke.setStrokeWidth(1.1f * d); stroke.setColor(0xE6E4E6EA);
        c.drawRoundRect(t, rad, rad, stroke);
        int col = color(g, v);
        double lo = g.lo(), hi = g.hi();
        float h = t.height();
        float titleH = Math.max(7 * d, Math.min(h * 0.085f, 16 * d)), valH = Math.max(8 * d, Math.min(h * 0.15f, 30 * d));
        String lab = LABEL[g.ch];
        txt(titleH, 0xFFF2F2F2, Paint.Align.CENTER); fit(lab, t.width() * 0.8f, titleH);
        c.drawText(lab, t.centerX(), t.top + titleH * 1.45f, text);
        float axisTs = Math.max(6 * d, Math.min(h * 0.055f, 10 * d));
        text.setTextSize(axisTs);
        float axisW = Math.max(text.measureText(fmtShort(hi)), text.measureText(fmtShort(lo))) + 8 * d;
        RectF gr = new RectF(t.left + axisW + 2 * d, t.top + titleH * 2.1f, t.right - 7 * d, t.bottom - valH * 1.45f);
        if (gr.height() > 4 * d && gr.width() > 4 * d) {
            stroke.setStrokeWidth(0.7f * d); stroke.setColor(0x1FFFFFFF);
            for (int k = 1; k <= 3; k++) { float y = gr.bottom - gr.height() * k / 4; c.drawLine(gr.left, y, gr.right, y, stroke); }
            for (int k = 1; k <= 5; k++) { float x = gr.left + gr.width() * k / 6; c.drawLine(x, gr.top, x, gr.bottom, stroke); }
            stroke.setColor(0xFF8C9096); stroke.setStrokeWidth(0.9f * d);
            c.drawLine(gr.left, gr.top, gr.left, gr.bottom, stroke); c.drawLine(gr.left, gr.bottom, gr.right, gr.bottom, stroke);
            txt(axisTs, 0xFFD8D8D8, Paint.Align.RIGHT);
            c.drawText(fmtShort(hi), gr.left - 3 * d, gr.top + axisTs * 0.8f, text);
            c.drawText(fmtShort(lo), gr.left - 3 * d, gr.bottom, text);
            String ul = unitLabel(g.ch);
            if (ul.length() > 0) { text.setTextAlign(Paint.Align.CENTER); text.setTextSize(axisTs * 0.9f); c.drawText(ul, t.left + axisW * 0.5f, t.bottom - valH * 0.55f, text); }
            if (spark != null && n > 1 && hi != lo) {
                path.reset(); line.reset(); boolean started = false; float lastX = gr.left, minY = gr.bottom;
                for (int i = 0; i < n; i++) {
                    float sv = spark[i]; if (Float.isNaN(sv)) continue;
                    float x = gr.left + gr.width() * i / (n - 1), y = gr.bottom - clamp01((sv - lo) / (hi - lo)) * gr.height();
                    if (!started) { path.moveTo(x, gr.bottom); path.lineTo(x, y); line.moveTo(x, y); started = true; } else { path.lineTo(x, y); line.lineTo(x, y); }
                    lastX = x; minY = Math.min(minY, y);
                }
                if (started) {
                    path.lineTo(lastX, gr.bottom); path.close();
                    c.save(); c.clipRect(gr);
                    fill.setShader(new LinearGradient(0, minY, 0, gr.bottom, dim(col, 0x80), dim(col, 0x14), Shader.TileMode.CLAMP)); c.drawPath(path, fill); fill.setShader(null);
                    stroke.setColor(col); stroke.setStrokeWidth(1.4f * d); stroke.setStrokeCap(Paint.Cap.ROUND); c.drawPath(line, stroke);
                    c.restore();
                }
            }
        }
        txt(valH, Color.WHITE, Paint.Align.CENTER);
        String vs = Sig.format(g.ch, v); fit(vs, t.width() * 0.6f, valH);
        c.drawText(vs, t.centerX(), t.bottom - valH * 0.38f, text);
    }

    void dial(Canvas c, Layouts.Gauge g, RectF r, double v) {
        float pad = 3 * d;
        RectF t = new RectF(r.left + pad, r.top + pad, r.right - pad, r.bottom - pad);
        float R = Math.min(t.width() / 2.08f, t.height() / 2.06f);
        float cx = t.centerX(), cy = t.centerY();
        int col = color(g, v);
        double lo = g.lo(), hi = g.hi();
        float frac = Double.isNaN(v) || hi == lo ? 0f : clamp01((v - lo) / (hi - lo));
        final float A0 = 120f, SW = 240f;
        boolean state = Sig.isState(g.ch);
        stroke.setStrokeCap(Paint.Cap.BUTT); fill.setStyle(Paint.Style.FILL); fill.setShader(null);
        fill.setShader(new RadialGradient(cx, cy, R * 0.8f, new int[] { 0xFF22272E, 0xFF15181C, 0x0015181C }, new float[] { 0f, 0.85f, 1f }, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, R * 0.8f, fill); fill.setShader(null);
        float rO = R, rI = R * 0.745f, rM = (rO + rI) / 2, bw = rO - rI;
        tmp.set(cx - rM, cy - rM, cx + rM, cy + rM);
        stroke.setStrokeWidth(bw); stroke.setColor(0xFF1A1D22); c.drawArc(tmp, A0, SW, false, stroke);
        if (frac > 0f) {
            stroke.setShader(new RadialGradient(cx, cy, rO, new int[] { dim(col, 0xFF), dim(col, 0xFF), blend(col, 0xFF000000, 0.28f) }, new float[] { 0f, rI / rO, 1f }, Shader.TileMode.CLAMP));
            c.drawArc(tmp, A0, SW * frac, false, stroke); stroke.setShader(null);
        }
        for (int i = 0; i <= 40; i++) {
            double a = ang(A0, SW, i / 40f); boolean major = i % 5 == 0;
            stroke.setColor(major ? 0xF2FFFFFF : 0x8CFFFFFF); stroke.setStrokeWidth((major ? 0.022f : 0.009f) * R);
            float r1 = rO - bw * (major ? 0.16f : 0.22f), r2 = rI + bw * (major ? 0.30f : 0.55f);
            c.drawLine(px(cx, a, r1), py(cy, a, r1), px(cx, a, r2), py(cy, a, r2), stroke);
        }
        path.reset();
        tmp.set(cx - rO, cy - rO, cx + rO, cy + rO); path.arcTo(tmp, A0, SW, true);
        double aEnd = ang(A0, SW, 1f);
        path.lineTo(px(cx, aEnd, rI), py(cy, aEnd, rI));
        tmp.set(cx - rI, cy - rI, cx + rI, cy + rI); path.arcTo(tmp, A0 + SW, -SW, false); path.close();
        glow.setStrokeWidth(0.07f * R); glow.setColor(0x1AFFFFFF); c.drawPath(path, glow);
        glow.setStrokeWidth(0.035f * R); glow.setColor(0x26FFFFFF); c.drawPath(path, glow);
        stroke.setShader(new SweepGradient(cx, cy, new int[] { 0xFFF4F4F4, 0xFF9EA3A9, 0xFFFFFFFF, 0xFF8D9298, 0xFFE9E9E9, 0xFFF4F4F4 }, null));
        stroke.setStrokeWidth(0.018f * R); stroke.setStrokeJoin(Paint.Join.ROUND); c.drawPath(path, stroke); stroke.setShader(null);
        float rS = R * 0.665f;
        tmp.set(cx - rS, cy - rS, cx + rS, cy + rS); stroke.setStrokeWidth(0.008f * R); stroke.setColor(0x66C9CED4); c.drawArc(tmp, A0, SW, false, stroke);
        if (!state) {
            txt(Math.max(0.075f * R, 6f * d), 0xE6FFFFFF, Paint.Align.CENTER);
            for (int k = 0; k <= 4; k++) { double a = ang(A0, SW, k / 4f); double sv = lo + (hi - lo) * k / 4.0; c.drawText(fmtShort(sv), px(cx, a, R * 0.60f), py(cy, a, R * 0.60f) + text.getTextSize() * 0.35f, text); }
        }
        float rZ = R * 0.535f; tmp.set(cx - rZ, cy - rZ, cx + rZ, cy + rZ); stroke.setStrokeWidth(0.014f * R);
        if (g.zOn && hi != lo) {
            float fo = clamp01((g.zO - lo) / (hi - lo)), fr = clamp01((g.zR - lo) / (hi - lo));
            if (g.zAbs) { stroke.setColor(dim(Layouts.ORANGE, 0xB0)); c.drawArc(tmp, A0, SW, false, stroke); }
            else if (g.zLow) {
                stroke.setColor(dim(Layouts.RED, 0xE0)); c.drawArc(tmp, A0, SW * fr, false, stroke);
                stroke.setColor(dim(Layouts.ORANGE, 0xD0)); c.drawArc(tmp, A0 + SW * fr, SW * (fo - fr), false, stroke);
                stroke.setColor(dim(Layouts.GREEN, 0x90)); c.drawArc(tmp, A0 + SW * fo, SW * (1 - fo), false, stroke);
            } else {
                stroke.setColor(dim(Layouts.GREEN, 0x90)); c.drawArc(tmp, A0, SW * fo, false, stroke);
                stroke.setColor(dim(Layouts.ORANGE, 0xD0)); c.drawArc(tmp, A0 + SW * fo, SW * (fr - fo), false, stroke);
                stroke.setColor(dim(Layouts.RED, 0xE0)); c.drawArc(tmp, A0 + SW * fr, SW * (1 - fr), false, stroke);
            }
        } else { stroke.setColor(0xB0C8553A); c.drawArc(tmp, A0, SW, false, stroke); }
        float rB = R * 0.49f; tmp.set(cx - rB, cy - rB, cx + rB, cy + rB);
        stroke.setStrokeWidth(0.03f * R); stroke.setColor(0x33A6DDF2); c.drawArc(tmp, A0, SW, false, stroke);
        if (frac > 0f) { stroke.setColor(0xD9A6DDF2); c.drawArc(tmp, A0, SW * frac, false, stroke); }
        fill.setShader(new RadialGradient(cx, cy, R * 0.45f, new int[] { 0xF29BEFFF, 0xCC2BB5E3, 0x66107096, 0x000E5A7C }, new float[] { 0f, 0.33f, 0.72f, 1f }, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, R * 0.45f, fill); fill.setShader(null);
        stroke.setStrokeWidth(0.011f * R); stroke.setColor(0xB3D6F6FF);
        for (int i = 0; i < 36; i++) { double a = Math.toRadians(i * 10.0); c.drawLine(px(cx, a, R * 0.31f), py(cy, a, R * 0.31f), px(cx, a, R * 0.37f), py(cy, a, R * 0.37f), stroke); }
        stroke.setStrokeWidth(0.006f * R); stroke.setColor(0x55BFEFFF); c.drawCircle(cx, cy, R * 0.41f, stroke); c.drawCircle(cx, cy, R * 0.20f, stroke);
        if (!Double.isNaN(v)) {
            double a = ang(A0, SW, frac); float ca = (float) Math.cos(a), sa = (float) Math.sin(a), nx = -sa, ny = ca;
            float tip = R * 0.93f, tail = R * 0.12f, wB = R * 0.028f, wT = R * 0.006f;
            path.reset();
            path.moveTo(cx - ca * tail + nx * wB * 0.7f, cy - sa * tail + ny * wB * 0.7f);
            path.lineTo(cx + ca * tip + nx * wT, cy + sa * tip + ny * wT);
            path.lineTo(cx + ca * tip - nx * wT, cy + sa * tip - ny * wT);
            path.lineTo(cx - ca * tail - nx * wB * 0.7f, cy - sa * tail - ny * wB * 0.7f); path.close();
            shadow.setMaskFilter(new BlurMaskFilter(Math.max(1f, 0.02f * R), BlurMaskFilter.Blur.NORMAL));
            c.save(); c.translate(0.015f * R, 0.025f * R); c.drawPath(path, shadow); c.restore();
            fill.setShader(new LinearGradient(cx, cy, cx + ca * tip, cy + sa * tip, 0xFFD9DCE0, 0xFFFFFFFF, Shader.TileMode.CLAMP));
            c.drawPath(path, fill); fill.setShader(null);
        }
        fill.setColor(0xFF0E1013); c.drawCircle(cx, cy, R * 0.125f, fill);
        fill.setShader(new RadialGradient(cx - R * 0.025f, cy - R * 0.025f, R * 0.10f, 0xFFF7F7F7, 0xFFA9AEB4, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, R * 0.095f, fill); fill.setShader(null);
        stroke.setStrokeWidth(0.008f * R); stroke.setColor(0x80D6F6FF); c.drawCircle(cx, cy, R * 0.15f, stroke);
        float xr = cx + R * 0.98f, xl = cx + R * 0.12f, tw = xr - xl;
        String lab = LABEL[g.ch];
        txt(0.16f * R, Color.WHITE, Paint.Align.RIGHT); fit(lab, tw, 0.16f * R);
        float labY = cy + R * 0.25f; c.drawText(lab, xr, labY, text);
        stroke.setStrokeWidth(0.006f * R); stroke.setColor(0x66FFFFFF); c.drawLine(xl + tw * 0.15f, labY + R * 0.05f, xr, labY + R * 0.05f, stroke);
        String vs = Sig.format(g.ch, v);
        txt(0.36f * R, Color.WHITE, Paint.Align.RIGHT); fit(vs, tw, 0.36f * R);
        c.drawText(vs, xr, cy + R * 0.70f, text);
        float by = cy + R * 0.84f, bh = R * 0.06f;
        stroke.setStrokeWidth(0.012f * R); stroke.setColor(0xCC8FD8EE);
        c.drawLine(cx - R * 0.15f, by + bh, xl + tw * 0.38f, by + bh, stroke); c.drawLine(xl + tw * 0.38f, by + bh, xl + tw * 0.44f, by, stroke);
        float dotR = bh * 0.38f;
        for (int k = 0; k < 5; k++) { fill.setColor((k + 0.5f) / 5 * 0.35f <= frac ? 0xFFA6DDF2 : 0xFF3A4A52); c.drawCircle(xl + tw * (0.05f + k * 0.065f), by + bh * 0.55f, dotR, fill); }
        float sx0 = xl + tw * 0.45f; int segN = 16; float sw = (xr - sx0) / segN;
        for (int k = 0; k < segN; k++) {
            float f = 0.35f + 0.65f * (k + 0.5f) / segN;
            fill.setColor(f <= frac || (k == 0 && frac > 0.35f) ? 0xFFA6DDF2 : 0xFF3A4A52);
            path.reset(); float x = sx0 + k * sw;
            path.moveTo(x + bh * 0.5f, by); path.lineTo(x + sw * 0.62f + bh * 0.5f, by); path.lineTo(x + sw * 0.62f, by + bh); path.lineTo(x, by + bh); path.close();
            c.drawPath(path, fill);
        }
    }

    private static double ang(float a0, float sw, float f) { return Math.toRadians(a0 + sw * f); }
    private static float px(float cx, double a, float rr) { return cx + rr * (float) Math.cos(a); }
    private static float py(float cy, double a, float rr) { return cy + rr * (float) Math.sin(a); }
}
