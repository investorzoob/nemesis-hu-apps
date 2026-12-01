package com.zubie.stingergauges;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

import java.util.Locale;

/** Draws one gauge in one of four styles. */
public final class GaugeRenderer {
    public static final int BG = 0xFF0C0D0F, CARD = 0xFF151A21, LINE = 0xFF262E38, TEXT = 0xFFEAF0F6, DIM = 0xFF7C8A99,
            ACCENT = 0xFF3DA5FF, OK = 0xFF4CD08A, WARN = 0xFFFF5A4E, AMBER = 0xFFFFB347;
    private final float d;
    private final Paint card = new Paint(Paint.ANTI_ALIAS_FLAG), arc = new Paint(Paint.ANTI_ALIAS_FLAG),
            fill = new Paint(Paint.ANTI_ALIAS_FLAG), text = new Paint(Paint.ANTI_ALIAS_FLAG), label = new Paint(Paint.ANTI_ALIAS_FLAG),
            tick = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF tmp = new RectF();
    private final Path path = new Path();

    public GaugeRenderer(float density) {
        d = density;
        jb4 = new Jb4Renderer(density);
        g70 = new G70Renderer(density);
        card.setColor(CARD);
        arc.setStyle(Paint.Style.STROKE); arc.setStrokeCap(Paint.Cap.ROUND);
        text.setColor(TEXT); text.setTextAlign(Paint.Align.CENTER); text.setFakeBoldText(true);
        label.setColor(DIM); label.setTextAlign(Paint.Align.CENTER);
        tick.setColor(DIM); tick.setStrokeWidth(1.5f * density);
        line.setStyle(Paint.Style.STROKE); line.setStrokeWidth(2.5f * density); line.setColor(ACCENT); line.setStrokeJoin(Paint.Join.ROUND);
    }

    private int colorFor(int ch, double v) {
        double w = Sig.WARN[ch];
        if (!Double.isNaN(w) && !Double.isNaN(v) && Math.abs(v) >= w) return WARN;
        if (!Double.isNaN(w) && !Double.isNaN(v) && Math.abs(v) >= w * 0.85) return AMBER;
        return ACCENT;
    }

    private final Jb4Renderer jb4;
    private final G70Renderer g70;

    public void draw(Canvas c, Layouts.Gauge g, RectF px, double v, boolean ok, float[] spark, int n) {
        if (g.style == Layouts.G70_CLUSTER) { g70.dial(c, g, px, ok ? v : Double.NaN); return; }
        if (g.style == Layouts.G70_MID) { g70.mid(c, g, px); return; }
        if (g.style == Layouts.JB4_DIAL) { jb4.dial(c, g, px, ok ? v : Double.NaN); return; }
        if (g.style == Layouts.JB4_GRAPH) { jb4.graph(c, g, px, ok ? v : Double.NaN, spark, n); return; }
        if (g.style == Layouts.OEM_SPORT || g.style == Layouts.OEM_COMFORT) { oem(c, g.ch, px, ok ? v : Double.NaN, g.style == Layouts.OEM_SPORT); return; }
        float pad = 5 * d;
        tmp.set(px.left + pad, px.top + pad, px.right - pad, px.bottom - pad);
        c.drawRoundRect(tmp, 10 * d, 10 * d, card);
        RectF r = new RectF(tmp);
        double shown = ok ? v : Double.NaN;
        switch (g.style) {
            case Layouts.DIAL: dial(c, g.ch, r, shown); break;
            case Layouts.BAR: bar(c, g.ch, r, shown); break;
            case Layouts.SPARK: spark(c, g.ch, r, shown, spark, n); break;
            default: digital(c, g.ch, r, shown); break;
        }
    }

    private void title(Canvas c, int ch, RectF r) {
        label.setTextSize(Math.min(16 * d, r.height() * 0.11f));
        label.setTextAlign(Paint.Align.LEFT);
        c.drawText(Sig.SHORT[ch], r.left + 10 * d, r.top + label.getTextSize() + 6 * d, label);
        label.setTextAlign(Paint.Align.CENTER);
    }

    private void dial(Canvas c, int ch, RectF r, double v) {
        title(c, ch, r);
        float size = Math.min(r.width(), r.height() - 20 * d) * 0.82f;
        float cx = r.centerX(), cy = r.centerY() + 10 * d;
        float sw = size * 0.085f;
        tmp.set(cx - size / 2, cy - size / 2, cx + size / 2, cy + size / 2);
        arc.setStrokeWidth(sw); arc.setColor(LINE);
        c.drawArc(tmp, 135, 270, false, arc);
        double min = Sig.MIN[ch], max = Sig.MAX[ch];
        if (ch == Sig.STEER) { min = -540; max = 540; }
        if (!Double.isNaN(v)) {
            double f = Math.max(0, Math.min(1, (v - min) / (max - min)));
            arc.setColor(colorFor(ch, v));
            if (min < 0) { // centre-zero gauge
                double z = (0 - min) / (max - min);
                float a0 = (float) (135 + 270 * z), sweep = (float) (270 * (f - z));
                c.drawArc(tmp, sweep >= 0 ? a0 : a0 + sweep, Math.abs(sweep), false, arc);
            } else c.drawArc(tmp, 135, (float) (270 * f), false, arc);
        }
        for (int i = 0; i <= 10; i++) {
            double a = Math.toRadians(135 + 27 * i);
            float r1 = size / 2 - sw * 1.1f, r2 = r1 - (i % 5 == 0 ? sw * 0.9f : sw * 0.5f);
            c.drawLine(cx + (float) Math.cos(a) * r1, cy + (float) Math.sin(a) * r1, cx + (float) Math.cos(a) * r2, cy + (float) Math.sin(a) * r2, tick);
        }
        text.setTextSize(size * 0.26f);
        c.drawText(Sig.format(ch, v), cx, cy + text.getTextSize() * 0.35f, text);
        label.setTextSize(size * 0.1f);
        c.drawText(Sig.UNIT[ch], cx, cy + size * 0.32f, label);
    }

    private void bar(Canvas c, int ch, RectF r, double v) {
        title(c, ch, r);
        boolean vertical = r.height() > r.width();
        double min = Sig.MIN[ch], max = Sig.MAX[ch];
        double f = Double.isNaN(v) ? 0 : Math.max(0, Math.min(1, (v - min) / (max - min)));
        text.setTextSize(Math.min(r.width() * 0.3f, r.height() * 0.16f));
        String s = Sig.format(ch, v) + (Sig.UNIT[ch].length() > 0 && Sig.UNIT[ch].length() < 3 ? Sig.UNIT[ch] : "");
        fill.setColor(LINE);
        if (vertical) {
            float top = r.top + 34 * d, bottom = r.bottom - text.getTextSize() - 18 * d;
            float w = Math.min(r.width() * 0.42f, 70 * d);
            tmp.set(r.centerX() - w / 2, top, r.centerX() + w / 2, bottom);
            c.drawRoundRect(tmp, 6 * d, 6 * d, fill);
            fill.setColor(colorFor(ch, v));
            tmp.top = (float) (bottom - (bottom - top) * f);
            if (f > 0) c.drawRoundRect(tmp, 6 * d, 6 * d, fill);
            c.drawText(s, r.centerX(), r.bottom - 12 * d, text);
        } else {
            float left = r.left + 14 * d, right = r.right - 14 * d;
            float h = Math.min(r.height() * 0.25f, 40 * d), cy = r.bottom - h - 14 * d;
            tmp.set(left, cy, right, cy + h);
            c.drawRoundRect(tmp, 6 * d, 6 * d, fill);
            fill.setColor(colorFor(ch, v));
            tmp.right = (float) (left + (right - left) * f);
            if (f > 0) c.drawRoundRect(tmp, 6 * d, 6 * d, fill);
            text.setTextSize(Math.min(r.height() * 0.32f, r.width() * 0.2f));
            c.drawText(s, r.centerX(), cy - 12 * d, text);
        }
    }

    private void digital(Canvas c, int ch, RectF r, double v) {
        title(c, ch, r);
        String s = Sig.format(ch, v);
        text.setTextSize(Math.min(r.height() * 0.5f, r.width() / Math.max(2.2f, s.length() * 0.62f)));
        text.setColor(ch == Sig.GLONG || ch == Sig.GLAT ? colorFor(ch, v) == ACCENT ? TEXT : colorFor(ch, v) : TEXT);
        c.drawText(s, r.centerX(), r.centerY() + text.getTextSize() * 0.38f, text);
        text.setColor(TEXT);
        label.setTextSize(Math.min(18 * d, r.height() * 0.12f));
        c.drawText(Sig.UNIT[ch], r.centerX(), r.bottom - 10 * d, label);
    }

    private void spark(Canvas c, int ch, RectF r, double v, float[] h, int n) {
        title(c, ch, r);
        label.setTextAlign(Paint.Align.RIGHT);
        text.setTextAlign(Paint.Align.RIGHT);
        text.setTextSize(Math.min(r.height() * 0.2f, 34 * d));
        c.drawText(Sig.format(ch, v) + " " + Sig.UNIT[ch], r.right - 10 * d, r.top + text.getTextSize() + 4 * d, text);
        text.setTextAlign(Paint.Align.CENTER);
        label.setTextAlign(Paint.Align.CENTER);
        if (n < 2) return;
        float top = r.top + text.getTextSize() + 14 * d, bottom = r.bottom - 10 * d, left = r.left + 10 * d, right = r.right - 10 * d;
        float lo = Float.MAX_VALUE, hi = -Float.MAX_VALUE;
        for (int i = 0; i < n; i++) if (!Float.isNaN(h[i])) { lo = Math.min(lo, h[i]); hi = Math.max(hi, h[i]); }
        if (lo == Float.MAX_VALUE) return;
        if (hi - lo < 1e-3) { hi += 1; lo -= 1; }
        path.reset();
        boolean started = false;
        for (int i = 0; i < n; i++) {
            if (Float.isNaN(h[i])) continue;
            float x = left + (right - left) * i / (n - 1f), y = bottom - (bottom - top) * (h[i] - lo) / (hi - lo);
            if (!started) { path.moveTo(x, y); started = true; } else path.lineTo(x, y);
        }
        line.setColor(colorFor(ch, v));
        c.drawPath(path, line);
    }

    // ---------------- OEM+ (chrome-bezel cluster inspired), ported from OBD Gauges v0.6 ----------------
    public static final int SPORT_RED = 0xFFE8262B, COMFORT_BLUE = 0xFF5EC8FF;
    private final Typeface light = Typeface.create("sans-serif-light", Typeface.NORMAL);
    private final Typeface medium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private final Paint of = new Paint(Paint.ANTI_ALIAS_FLAG), os = new Paint(Paint.ANTI_ALIAS_FLAG), ot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF ort = new RectF();

    private float fit(String s, float maxW, float maxH, Typeface tf) {
        ot.setTypeface(tf); ot.setTextSize(maxH);
        float w = ot.measureText(s);
        if (w > maxW && w > 0) ot.setTextSize(maxH * maxW / w);
        return ot.getTextSize();
    }

    static double niceStep(double range, int target) {
        double raw = Math.abs(range) / Math.max(1, target);
        double mag = Math.pow(10, Math.floor(Math.log10(raw)));
        double[] m = { 1, 2, 2.5, 5, 10 };
        for (double k : m) if (raw <= k * mag) return k * mag;
        return 10 * mag;
    }

    static String fmtShortPub(double x) { return fmtShort(x); }
    private static String fmtShort(double x) {
        double r = Math.round(x * 10) / 10.0;
        return r == Math.rint(r) ? String.valueOf((long) r) : String.format(Locale.US, "%.1f", r);
    }

    private static int alpha(int col, int a) { return (col & 0x00FFFFFF) | (a << 24); }

    private void oem(Canvas c, int ch, RectF r, double v, boolean sport) {
        int accent = sport ? SPORT_RED : COMFORT_BLUE;
        int numCol = sport ? 0xFFF2F2F2 : 0xFFFFFFFF;
        float size = Math.min(r.width(), r.height()) - 6 * d;
        float cx = r.centerX(), cy = r.centerY(), rad = size / 2f;
        os.setStyle(Paint.Style.STROKE); ot.setTextAlign(Paint.Align.CENTER); ot.setColor(Color.WHITE);
        // black face with radial depth
        of.setStyle(Paint.Style.FILL);
        of.setShader(new RadialGradient(cx, cy - rad * 0.2f, rad, new int[] { 0xFF1C1E22, 0xFF07080A }, null, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, rad, of); of.setShader(null);
        // thin chrome bezel
        float bz = Math.max(1.5f * d, rad * 0.035f);
        os.setStrokeCap(Paint.Cap.BUTT); os.setStrokeWidth(bz);
        os.setShader(new LinearGradient(cx - rad, cy - rad, cx + rad, cy + rad, new int[] { 0xFFF4F6F8, 0xFF6B6F75, 0xFFDADDE1, 0xFF4A4D52, 0xFFEDEFF2 }, null, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, rad - bz / 2, os); os.setShader(null);
        os.setStrokeWidth(Math.max(1f, d * 0.8f)); os.setColor(0xFF2E3136); c.drawCircle(cx, cy, rad - bz * 1.6f, os);
        float ringR = rad * 0.86f;
        ort.set(cx - ringR, cy - ringR, cx + ringR, cy + ringR);
        if (Sig.isState(ch)) { // gear / mode / odometer style info dial
            ot.setColor(0xFF9AA0A6); fit(Sig.NAME[ch].toUpperCase(Locale.US), rad * 1.1f, rad * 0.13f, medium);
            c.drawText(Sig.NAME[ch].toUpperCase(Locale.US), cx, cy - rad * 0.40f, ot);
            String gs = Sig.format(ch, v);
            ot.setColor(Color.WHITE); fit(gs, rad * 1.35f, rad * (gs.length() <= 2 ? 0.8f : 0.36f), light);
            c.drawText(gs, cx, cy + ot.getTextSize() * 0.36f, ot);
            if (Sig.UNIT[ch].length() > 0) { ot.setColor(0xFF9AA0A6); fit(Sig.UNIT[ch], rad, rad * 0.12f, medium); c.drawText(Sig.UNIT[ch], cx, cy + rad * 0.55f, ot); }
            os.setStrokeWidth(rad * 0.025f); os.setColor(alpha(accent, 0xC0));
            c.drawArc(ort, 135f, 270f, false, os);
            return;
        }
        float start = 135f, sweep = 270f;
        double lo = Sig.MIN[ch], hi = Sig.MAX[ch];
        if (ch == Sig.STEER) { lo = -540; hi = 540; }
        double frac = Double.isNaN(v) || hi == lo ? 0 : Math.max(0, Math.min(1, (v - lo) / (hi - lo)));
        double warnV = Sig.WARN[ch];
        boolean warnZone = !Double.isNaN(warnV) && lo >= 0;
        boolean warn = !Double.isNaN(warnV) && !Double.isNaN(v) && Math.abs(v) >= warnV;
        double wFrac = warnZone ? (warnV - lo) / (hi - lo) : 1;
        // faint accent track + lit sweep (illumination ring); centre-zero channels light from zero
        os.setStrokeWidth(rad * 0.018f); os.setColor(alpha(accent, 0x40)); c.drawArc(ort, start, sweep, false, os);
        os.setStrokeWidth(rad * 0.03f); os.setColor(alpha(accent, 0xC0));
        if (lo < 0) { double z = -lo / (hi - lo); float a0 = (float) (start + sweep * z), sw = (float) (sweep * (frac - z)); c.drawArc(ort, sw >= 0 ? a0 : a0 + sw, Math.abs(sw), false, os); }
        else c.drawArc(ort, start, (float) (sweep * frac), false, os);
        // red redline / warning zone on the outer edge
        if (warnZone) {
            float zr = rad * 0.90f; RectF zt = new RectF(cx - zr, cy - zr, cx + zr, cy + zr);
            os.setStrokeWidth(rad * 0.05f); os.setColor(0xFFD7191E);
            c.drawArc(zt, (float) (start + sweep * wFrac), (float) (sweep * (1 - wFrac)), false, os);
        }
        // ticks: majors with clean numerals, 4 minors between
        boolean bigDial = rad > 120 * d;
        double step = niceStep(hi - lo, bigDial ? 8 : 4);
        double minor = step / (bigDial ? 5 : 2);
        ot.setTypeface(light); ot.setTextSize(Math.max(8 * d, rad * (bigDial ? 0.12f : 0.17f)));
        double t = Math.ceil(lo / minor) * minor; int guard = 0;
        while (t <= hi + minor * 0.001 && guard++ < 200) {
            double a = Math.toRadians(start + sweep * (t - lo) / (hi - lo));
            float ca = (float) Math.cos(a), sa = (float) Math.sin(a);
            boolean major = Math.abs(t / step - Math.round(t / step)) < 0.01;
            boolean end = Math.abs(t - lo) < minor * 0.01 || Math.abs(t - hi) < minor * 0.01;
            boolean inRed = warnZone && t >= warnV;
            float r1 = rad * 0.84f, r2 = r1 - rad * (major ? 0.09f : 0.045f);
            os.setStrokeWidth(major ? Math.max(1.5f, rad * 0.016f) : Math.max(1f, rad * 0.008f));
            os.setColor(inRed ? 0xFFFF3B3B : major ? numCol : 0xFF8A8F96);
            c.drawLine(cx + r1 * ca, cy + r1 * sa, cx + r2 * ca, cy + r2 * sa, os);
            if (major && (bigDial || !end)) {
                float r3 = r2 - ot.getTextSize() * 0.95f;
                ot.setColor(inRed ? 0xFFFF4A4A : numCol);
                c.drawText(fmtShort(t), cx + r3 * ca, cy + r3 * sa + ot.getTextSize() * 0.36f, ot);
            }
            t += minor;
        }
        // label + digital value
        String ttl = bigDial ? (ch == Sig.WHP ? "POWER (EST.)" : Sig.NAME[ch].toUpperCase(Locale.US)) + (Sig.UNIT[ch].length() > 0 ? "  " + Sig.UNIT[ch] : "")
                : Sig.SHORT[ch] + (Sig.UNIT[ch].length() > 0 && !Sig.SHORT[ch].toLowerCase(Locale.US).endsWith(" " + Sig.UNIT[ch].toLowerCase(Locale.US)) ? " " + Sig.UNIT[ch] : "");
        ot.setColor(0xFF9AA0A6); fit(ttl, rad * (bigDial ? 0.95f : 0.9f), rad * (bigDial ? 0.085f : 0.14f), medium); c.drawText(ttl, cx, cy + rad * (bigDial ? 0.30f : 0.36f), ot);
        String vs = Sig.format(ch, v);
        ot.setColor(warn ? 0xFFFF3B3B : Color.WHITE);
        fit(vs, rad * (bigDial ? 0.75f : 0.8f), rad * (bigDial ? 0.24f : 0.30f), light); c.drawText(vs, cx, cy + rad * (bigDial ? 0.60f : 0.70f), ot);
        // slim white needle with accent glow
        if (!Double.isNaN(v)) {
            double a = Math.toRadians(start + sweep * frac); float ca = (float) Math.cos(a), sa = (float) Math.sin(a);
            float tip = rad * 0.83f, tail = rad * 0.14f;
            os.setStrokeCap(Paint.Cap.ROUND);
            float[][] glow = { { 5.5f, 0x22 }, { 3.2f, 0x44 } };
            for (float[] gl : glow) {
                os.setStrokeWidth(Math.max(2f * d, rad * 0.022f) * gl[0]); os.setColor(alpha(accent, (int) gl[1]));
                c.drawLine(cx - tail * ca, cy - tail * sa, cx + tip * ca, cy + tip * sa, os);
            }
            os.setStrokeWidth(Math.max(1.5f * d, rad * 0.018f)); os.setColor(Color.WHITE);
            c.drawLine(cx - tail * ca, cy - tail * sa, cx + tip * ca, cy + tip * sa, os);
        }
        // centre cap with chrome rim
        of.setColor(0xFF111214); c.drawCircle(cx, cy, rad * 0.075f, of);
        os.setStrokeWidth(Math.max(1f, rad * 0.012f));
        os.setShader(new LinearGradient(cx, cy - rad * 0.08f, cx, cy + rad * 0.08f, 0xFFE6E8EB, 0xFF55585D, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, rad * 0.075f, os); os.setShader(null);
        os.setStrokeCap(Paint.Cap.BUTT);
    }
}
