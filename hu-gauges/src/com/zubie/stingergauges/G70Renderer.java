package com.zubie.stingergauges;

import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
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
 * Chrome-bezel cluster style (upstream look, relabeled for Stinger; not official Kia cluster artwork): black face, thick brushed-chrome
 * bezel, white numerals and fine ticks, red/orange lit sweep from zero to a white needle, chrome centre cap, optional thin
 * blue glow arc (gauge colour = blue) and red zone (gauge zones). The speedometer adds the small inner km/h scale and a
 * small bottom sub-dial (12V charge - the fuel level is not a confirmed head-unit signal). "MID panel" is the centre
 * information panel: gear, outside temp, a list of horizontal blue bar gauges, trip / drive mode / odometer.
 * Only real head-unit signals are drawn; anything without data shows "--".
 */
final class G70Renderer {
    static final int LIT = 0xFFFF4A1C, BLUE_GLOW = 0xFF3FA9FF, BAR_BLUE = 0xFF2F8CFF, RED_ZONE = 0xFFD7191E;
    private final float d;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), stroke = new Paint(Paint.ANTI_ALIAS_FLAG),
            text = new Paint(Paint.ANTI_ALIAS_FLAG), blur = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF tmp = new RectF();
    private final Path path = new Path();
    private static final Typeface LIGHT = Typeface.create("sans-serif-light", Typeface.NORMAL),
            MED = Typeface.create("sans-serif", Typeface.NORMAL), COND = Typeface.create("sans-serif-condensed", Typeface.NORMAL);

    G70Renderer(float density) {
        d = density;
        stroke.setStyle(Paint.Style.STROKE);
        blur.setStyle(Paint.Style.STROKE); blur.setStrokeCap(Paint.Cap.ROUND);
    }

    private static float clamp01(double x) { return (float) Math.max(0, Math.min(1, x)); }
    private static int alpha(int c, int a) { return (c & 0x00FFFFFF) | (a << 24); }
    private void txt(Typeface tf, float size, int col, Paint.Align a) { text.setTypeface(tf); text.setTextSize(size); text.setColor(col); text.setTextAlign(a); text.setFakeBoldText(false); }
    private void fit(String s, float maxW) { float w = text.measureText(s); if (w > maxW && w > 0) text.setTextSize(text.getTextSize() * maxW / w); }
    private static String num(double x) { return Math.abs(x - Math.rint(x)) < 1e-6 ? String.format(Locale.US, "%.0f", x) : String.format(Locale.US, "%.1f", x); }

    static String label(int ch) {
        switch (ch) {
            case Sig.SPEED: return "MPH";
            case Sig.PEDAL: return "THROTTLE %";
            case Sig.BRAKE: return "BRAKE %";
            case Sig.STEER: return "STEERING °";
            case Sig.GLONG: return "ACCEL g";
            case Sig.GLAT: return "LATERAL g";
            case Sig.WHP: return "EST. WHP";
            case Sig.GPS: return "GPS MPH";
            case Sig.BAT12: return "12V %";
            case Sig.OUTTEMP: return "OUTSIDE °F";
            case Sig.TRIP: return "TRIP MI";
            case Sig.ODO: return "ODO MI";
            default: return Sig.SHORT[ch];
        }
    }

    private double ang(double f) { return Math.toRadians(140 + 260 * f); }
    private float px(float cx, double a, float r) { return cx + r * (float) Math.cos(a); }
    private float py(float cy, double a, float r) { return cy + r * (float) Math.sin(a); }

    /** Brushed chrome ring between rOut and rIn. */
    private void bezel(Canvas c, float cx, float cy, float rOut, float rIn) {
        float w = rOut - rIn, rm = (rOut + rIn) / 2;
        stroke.setStrokeWidth(w); stroke.setStrokeCap(Paint.Cap.BUTT);
        stroke.setShader(new SweepGradient(cx, cy, new int[] { 0xFFE9ECEF, 0xFF8E949B, 0xFFF7F8F9, 0xFF6E747B, 0xFFD5D9DD, 0xFF7C828A, 0xFFF2F3F5, 0xFF9AA0A7, 0xFFE9ECEF }, null));
        c.drawCircle(cx, cy, rm, stroke); stroke.setShader(null);
        // brushed look: light radial streak on top + dark edges
        stroke.setShader(new RadialGradient(cx, cy, rOut, new int[] { 0x00000000, 0x00000000, 0x50FFFFFF, 0x30000000 }, new float[] { 0f, rIn / rOut, (rIn + w * 0.45f) / rOut, 1f }, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, rm, stroke); stroke.setShader(null);
        stroke.setStrokeWidth(Math.max(1f, w * 0.06f));
        stroke.setColor(0xFF2A2D31); c.drawCircle(cx, cy, rOut - stroke.getStrokeWidth() / 2, stroke);
        stroke.setColor(0xFF121315); c.drawCircle(cx, cy, rIn + stroke.getStrokeWidth() / 2, stroke);
    }

    void dial(Canvas c, Layouts.Gauge g, RectF r, double v) {
        float pad = 4 * d;
        float R = Math.min(r.width(), r.height()) / 2f - pad, cx = r.centerX(), cy = r.centerY();
        double lo = g.lo(), hi = g.hi();
        float frac = Double.isNaN(v) || hi == lo ? 0f : clamp01((v - lo) / (hi - lo));
        boolean state = Sig.isState(g.ch);
        float rFace = R * 0.89f;
        // face
        fill.setStyle(Paint.Style.FILL);
        fill.setShader(new RadialGradient(cx, cy - R * 0.25f, rFace * 1.1f, new int[] { 0xFF1A1C20, 0xFF08090B, 0xFF030304 }, new float[] { 0f, 0.7f, 1f }, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, rFace, fill); fill.setShader(null);
        bezel(c, cx, cy, R, rFace);
        // thin blue glow arc around the inner edge (gauge colour = blue)
        if (g.color == Layouts.BLUE || g.color == BLUE_GLOW) {
            float rg = rFace * 0.975f; tmp.set(cx - rg, cy - rg, cx + rg, cy + rg);
            blur.setMaskFilter(new BlurMaskFilter(Math.max(1f, R * 0.025f), BlurMaskFilter.Blur.NORMAL));
            blur.setStrokeWidth(R * 0.03f); blur.setColor(alpha(BLUE_GLOW, 0x90)); c.drawArc(tmp, 130, 280, false, blur); blur.setMaskFilter(null);
            stroke.setStrokeWidth(R * 0.01f); stroke.setStrokeCap(Paint.Cap.ROUND); stroke.setColor(0xFF8FD0FF); c.drawArc(tmp, 130, 280, false, stroke);
            stroke.setStrokeCap(Paint.Cap.BUTT);
        }
        float rT = rFace * 0.92f;
        if (state) { stateFace(c, g, cx, cy, R, v); return; }
        // red zone
        if (g.zOn && hi != lo) {
            float fz = clamp01((g.zR - lo) / (hi - lo));
            float rz = rT - R * 0.035f; tmp.set(cx - rz, cy - rz, cx + rz, cy + rz);
            stroke.setStrokeWidth(R * 0.06f); stroke.setColor(RED_ZONE);
            if (g.zLow) c.drawArc(tmp, 140, 260 * fz, false, stroke); else c.drawArc(tmp, 140 + 260 * fz, 260 * (1 - fz), false, stroke);
        }
        // lit sweep from zero to the needle
        if (frac > 0) {
            float rl = rT - R * 0.012f; tmp.set(cx - rl, cy - rl, cx + rl, cy + rl);
            blur.setMaskFilter(new BlurMaskFilter(Math.max(1f, R * 0.03f), BlurMaskFilter.Blur.NORMAL));
            blur.setStrokeCap(Paint.Cap.BUTT); blur.setStrokeWidth(R * 0.06f); blur.setColor(alpha(LIT, 0x70)); c.drawArc(tmp, 140, 260 * frac, false, blur); blur.setMaskFilter(null);
            stroke.setStrokeWidth(R * 0.028f); stroke.setShader(new SweepGradient(cx, cy, new int[] { 0xFFFF7A2E, LIT, 0xFFFF2A14, 0xFFFF7A2E }, null));
            c.drawArc(tmp, 140, 260 * frac, false, stroke); stroke.setShader(null);
        }
        // ticks + numerals
        double step = GaugeRenderer.niceStep(hi - lo, g.ch == Sig.SPEED ? 9 : 8), minor = step / (g.ch == Sig.SPEED ? 4 : 5);
        int nMin = (int) Math.round((hi - lo) / minor);
        for (int i = 0; i <= nMin; i++) {
            double tv = lo + i * minor; double a = ang((tv - lo) / (hi - lo));
            boolean major = Math.abs(Math.IEEEremainder(tv - lo, step)) < minor * 0.01;
            boolean mid = !major && Math.abs(Math.IEEEremainder(tv - lo, step / 2)) < minor * 0.01;
            float len = major ? R * 0.085f : mid ? R * 0.055f : R * 0.035f;
            stroke.setStrokeWidth(major ? R * 0.014f : R * 0.006f); stroke.setColor(major ? 0xFFFFFFFF : 0xCCFFFFFF);
            c.drawLine(px(cx, a, rT), py(cy, a, rT), px(cx, a, rT - len), py(cy, a, rT - len), stroke);
        }
        txt(LIGHT, R * (g.ch == Sig.SPEED ? 0.115f : 0.135f), 0xFFFFFFFF, Paint.Align.CENTER);
        float rN = rT - R * 0.20f;
        for (double tv = lo; tv <= hi + step * 0.01; tv += step) {
            double a = ang((tv - lo) / (hi - lo));
            c.drawText(num(tv), px(cx, a, rN), py(cy, a, rN) + text.getTextSize() * 0.36f, text);
        }
        // speedometer: small inner km/h scale + 12V sub-dial
        boolean speedo = g.ch == Sig.SPEED || g.ch == Sig.GPS;
        if (speedo) {
            double kmMax = hi / Sig.KMH_TO_MPH;
            double ks = kmMax > 250 ? 40 : 20;
            float rk = rT - R * 0.36f;
            txt(MED, R * 0.055f, 0xB3FFFFFF, Paint.Align.CENTER);
            stroke.setStrokeWidth(R * 0.005f); stroke.setColor(0x99FFFFFF);
            for (double k = 0; k <= kmMax + 0.1; k += ks / 2) {
                double mph = k * Sig.KMH_TO_MPH; if (mph < lo) continue;
                double a = ang((mph - lo) / (hi - lo));
                c.drawLine(px(cx, a, rk + R * 0.05f), py(cy, a, rk + R * 0.05f), px(cx, a, rk + R * 0.075f), py(cy, a, rk + R * 0.075f), stroke);
                if (Math.abs(Math.IEEEremainder(k, ks)) < 0.01) c.drawText(num(k), px(cx, a, rk), py(cy, a, rk) + text.getTextSize() * 0.36f, text);
            }
            subDial(c, Sig.BAT12, cx, cy + R * 0.56f, R * 0.17f);
        }
        // label + digital value
        txt(MED, R * 0.075f, 0xFFD8DCE0, Paint.Align.CENTER);
        String lab = label(g.ch); fit(lab, R * 0.7f);
        c.drawText(lab, cx, cy - R * 0.30f, text);
        if (speedo) { txt(MED, R * 0.05f, 0x99FFFFFF, Paint.Align.CENTER); c.drawText("km/h", cx, cy - R * 0.21f, text); }
        txt(LIGHT, R * 0.17f, 0xFFFFFFFF, Paint.Align.CENTER);
        String vs = Sig.format(g.ch, v); fit(vs, R * 0.7f);
        c.drawText(vs, cx, cy + R * (speedo ? 0.30f : 0.36f), text);
        needle(c, cx, cy, R, rT, Double.isNaN(v) ? -1 : frac);
    }

    private void needle(Canvas c, float cx, float cy, float R, float rT, float frac) {
        if (frac >= 0) {
            double a = ang(frac); float ca = (float) Math.cos(a), sa = (float) Math.sin(a), nx = -sa, ny = ca;
            float tip = rT - R * 0.005f, tail = R * 0.16f, wB = R * 0.022f, wT = R * 0.006f;
            path.reset();
            path.moveTo(cx - ca * tail + nx * wB, cy - sa * tail + ny * wB);
            path.lineTo(cx + ca * tip + nx * wT, cy + sa * tip + ny * wT);
            path.lineTo(cx + ca * tip - nx * wT, cy + sa * tip - ny * wT);
            path.lineTo(cx - ca * tail - nx * wB, cy - sa * tail - ny * wB); path.close();
            fill.setStyle(Paint.Style.FILL);
            fill.setColor(0x66FF5A2A); fill.setMaskFilter(new BlurMaskFilter(Math.max(1f, R * 0.02f), BlurMaskFilter.Blur.NORMAL));
            c.drawPath(path, fill); fill.setMaskFilter(null);
            fill.setColor(0xFFFFFFFF);
            fill.setShader(new LinearGradient(cx, cy, cx + ca * tip, cy + sa * tip, 0xFFE9EBEE, 0xFFFFFFFF, Shader.TileMode.CLAMP));
            c.drawPath(path, fill); fill.setShader(null);
        }
        // chrome centre cap
        fill.setColor(0xFF0B0C0E); c.drawCircle(cx, cy, R * 0.105f, fill);
        fill.setShader(new SweepGradient(cx, cy, new int[] { 0xFFF2F3F5, 0xFF7D838A, 0xFFFFFFFF, 0xFF6C7279, 0xFFF2F3F5 }, null));
        c.drawCircle(cx, cy, R * 0.085f, fill); fill.setShader(null);
        fill.setShader(new RadialGradient(cx - R * 0.02f, cy - R * 0.02f, R * 0.06f, 0xFF4A4E54, 0xFF15171A, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, R * 0.055f, fill); fill.setShader(null);
    }

    /** Small half-circle sub-dial at the bottom of the speedo (fuel position on the real cluster). */
    private void subDial(Canvas c, int ch, float cx, float cy, float r) {
        boolean ok = Hub.ok[ch]; double v = ok ? Hub.now[ch] : Double.NaN;
        float f = Double.isNaN(v) ? -1 : clamp01((v - Sig.MIN[ch]) / (Sig.MAX[ch] - Sig.MIN[ch]));
        tmp.set(cx - r, cy - r, cx + r, cy + r);
        stroke.setStrokeWidth(r * 0.05f); stroke.setColor(0xCCFFFFFF); c.drawArc(tmp, 200, 140, false, stroke);
        for (int i = 0; i <= 4; i++) { double a = Math.toRadians(200 + 35 * i); float l = i % 2 == 0 ? r * 0.22f : r * 0.12f;
            stroke.setStrokeWidth(r * (i % 2 == 0 ? 0.06f : 0.035f)); c.drawLine(px(cx, a, r), py(cy, a, r), px(cx, a, r - l), py(cy, a, r - l), stroke); }
        txt(MED, r * 0.30f, 0xFFFFFFFF, Paint.Align.CENTER);
        c.drawText("E", px(cx, Math.toRadians(200), r * 1.25f), py(cy, Math.toRadians(200), r * 1.25f) + r * 0.1f, text);
        c.drawText("F", px(cx, Math.toRadians(340), r * 1.25f), py(cy, Math.toRadians(340), r * 1.25f) + r * 0.1f, text);
        txt(MED, r * 0.32f, 0xFFB8BEC4, Paint.Align.CENTER);
        c.drawText("12V " + (ok ? Sig.format(ch, v) + "%" : "--"), cx, cy + r * 0.45f, text);
        if (f >= 0) {
            double a = Math.toRadians(200 + 140 * f);
            stroke.setStrokeWidth(r * 0.07f); stroke.setColor(LIT); stroke.setStrokeCap(Paint.Cap.ROUND);
            c.drawLine(cx, cy, px(cx, a, r * 0.92f), py(cy, a, r * 0.92f), stroke); stroke.setStrokeCap(Paint.Cap.BUTT);
            fill.setColor(0xFFB8BEC4); c.drawCircle(cx, cy, r * 0.1f, fill);
        }
    }

    /** Gear / parking brake / odometer etc. on a cluster face: big white text, no needle. */
    private void stateFace(Canvas c, Layouts.Gauge g, float cx, float cy, float R, double v) {
        txt(MED, R * 0.10f, 0xFFD8DCE0, Paint.Align.CENTER); c.drawText(label(g.ch), cx, cy - R * 0.38f, text);
        txt(LIGHT, R * (g.ch == Sig.GEAR ? 0.6f : 0.25f), 0xFFFFFFFF, Paint.Align.CENTER);
        String vs = Sig.format(g.ch, v); fit(vs, R * 1.3f);
        c.drawText(vs, cx, cy + text.getTextSize() * 0.35f, text);
        float rl = R * 0.75f; tmp.set(cx - rl, cy - rl, cx + rl, cy + rl);
        stroke.setStrokeWidth(R * 0.02f); stroke.setColor(alpha(LIT, 0xC0)); c.drawArc(tmp, 140, 260, false, stroke);
    }

    // ---------------- MID panel ----------------

    private static final int[] BARS = { Sig.PEDAL, Sig.BRAKE, Sig.STEER, Sig.GLONG };
    private static final String[] BAR_LABEL = { "Throttle", "Brake", "Steering", "Accel" };
    private static final String[] BAR_UNIT = { "%", "%", "°", "g" };
    private static final double[][] BAR_RANGE = { { 0, 100 }, { 0, 100 }, { -540, 540 }, { -0.5, 1.0 } };

    void mid(Canvas c, Layouts.Gauge g, RectF r) {
        float pad = 6 * d;
        RectF t = new RectF(r.left + pad, r.top + pad, r.right - pad, r.bottom - pad);
        float h = t.height(), w = t.width(), rad = Math.min(14 * d, h * 0.05f);
        fill.setStyle(Paint.Style.FILL);
        fill.setShader(new LinearGradient(0, t.top, 0, t.bottom, 0xFF101318, 0xFF06070A, Shader.TileMode.CLAMP));
        c.drawRoundRect(t, rad, rad, fill); fill.setShader(null);
        stroke.setStrokeWidth(1.5f * d); stroke.setShader(new LinearGradient(0, t.top, 0, t.bottom, 0xFF5A6068, 0xFF23262B, Shader.TileMode.CLAMP));
        c.drawRoundRect(t, rad, rad, stroke); stroke.setShader(null);
        float L = t.left + w * 0.06f, Rr = t.right - w * 0.06f;
        // top row: gear (A icon + big letter) left, outside temp right
        float topY = t.top + h * 0.15f;
        boolean gok = Hub.ok[Sig.GEAR]; double gv = gok ? Hub.now[Sig.GEAR] : Double.NaN;
        String gs = Sig.format(Sig.GEAR, gv);
        boolean auto = gok && (int) gv == Sig.GEAR_D;
        float ib = h * 0.06f;
        if (auto || (gok && (int) gv >= 10)) {
            tmp.set(L, topY - ib * 1.1f, L + ib, topY - ib * 0.1f);
            stroke.setStrokeWidth(1.2f * d); stroke.setColor(0xFFCFD3D8); c.drawRoundRect(tmp, ib * 0.2f, ib * 0.2f, stroke);
            txt(MED, ib * 0.75f, 0xFFCFD3D8, Paint.Align.CENTER); c.drawText((int) gv >= 10 ? "M" : "A", tmp.centerX(), tmp.bottom - ib * 0.22f, text);
        }
        txt(LIGHT, h * 0.13f, 0xFFFFFFFF, Paint.Align.LEFT);
        c.drawText((int) gv >= 10 ? gs.substring(1) : gs, L + ib * 1.35f, topY, text);
        boolean tok = Hub.ok[Sig.OUTTEMP];
        txt(LIGHT, h * 0.07f, tok ? 0xFFFFFFFF : 0x80FFFFFF, Paint.Align.RIGHT);
        c.drawText((tok ? Sig.format(Sig.OUTTEMP, Hub.now[Sig.OUTTEMP]) : "--") + "°F", Rr, topY - h * 0.01f, text);
        stroke.setStrokeWidth(1f * d); stroke.setColor(0xFF2C3036);
        float sep1 = topY + h * 0.045f; c.drawLine(t.left + w * 0.04f, sep1, t.right - w * 0.04f, sep1, stroke);
        // title
        txt(MED, h * 0.058f, 0xFFFFFFFF, Paint.Align.CENTER);
        c.drawText("Driving Info", t.centerX(), sep1 + h * 0.085f, text);
        // horizontal bar list
        float y0 = sep1 + h * 0.15f, rowH = h * 0.135f;
        for (int i = 0; i < BARS.length; i++) {
            int ch = BARS[i]; boolean ok = Hub.ok[ch]; double v = ok ? Hub.now[ch] : Double.NaN;
            float y = y0 + i * rowH;
            txt(MED, h * 0.045f, 0xFFE6E8EB, Paint.Align.LEFT); c.drawText(BAR_LABEL[i] + " " + BAR_UNIT[i], L, y, text);
            txt(MED, h * 0.05f, 0xFFFFFFFF, Paint.Align.RIGHT); c.drawText(ok ? Sig.format(ch, v) : "--", Rr, y, text);
            double lo = BAR_RANGE[i][0], hi = BAR_RANGE[i][1];
            float bt = y + h * 0.022f, bb = bt + h * 0.032f, bl = L + w * 0.08f, br = Rr - w * 0.08f;
            tmp.set(bl, bt, br, bb); fill.setColor(0xFF1C2128); c.drawRect(tmp, fill);
            if (ok) {
                float f = clamp01((v - lo) / (hi - lo)), z = lo < 0 ? clamp01(-lo / (hi - lo)) : 0f;
                float x0 = bl + (br - bl) * Math.min(f, z), x1 = bl + (br - bl) * Math.max(f, z);
                tmp.set(x0, bt, x1, bb);
                fill.setShader(new LinearGradient(0, bt, 0, bb, 0xFF66B4FF, BAR_BLUE, Shader.TileMode.CLAMP)); c.drawRect(tmp, fill); fill.setShader(null);
            }
            for (int k = 0; k <= 4; k++) { float x = bl + (br - bl) * k / 4f; stroke.setColor(0xFF6A7078); stroke.setStrokeWidth(1f * d); c.drawLine(x, bb, x, bb + h * 0.012f, stroke); }
            txt(MED, h * 0.032f, 0xFF9AA0A7, Paint.Align.RIGHT); c.drawText(num(lo), bl - w * 0.015f, bb, text);
            text.setTextAlign(Paint.Align.LEFT); c.drawText(num(hi), br + w * 0.015f, bb, text);
        }
        // bottom row: trip | drive mode (red, only when the car reports one) | odometer
        float sep2 = t.bottom - h * 0.13f;
        stroke.setColor(0xFF2C3036); stroke.setStrokeWidth(1f * d); c.drawLine(t.left + w * 0.04f, sep2, t.right - w * 0.04f, sep2, stroke);
        float by = t.bottom - h * 0.045f;
        txt(MED, h * 0.052f, 0xFFFFFFFF, Paint.Align.LEFT);
        c.drawText((Hub.ok[Sig.TRIP] ? Sig.format(Sig.TRIP, Hub.now[Sig.TRIP]) : "--") + " mi trip", L, by, text);
        txt(MED, h * 0.052f, 0xFFFFFFFF, Paint.Align.RIGHT);
        c.drawText((Hub.ok[Sig.ODO] ? Sig.format(Sig.ODO, Hub.now[Sig.ODO]) : "--") + " mi", Rr, by, text);
        if (Hub.ok[Sig.DMODE]) {
            txt(MED, h * 0.056f, 0xFFFF2A1E, Paint.Align.CENTER); text.setFakeBoldText(true);
            c.drawText(Sig.modeName((int) Math.round(Hub.now[Sig.DMODE])), t.centerX(), by, text); text.setFakeBoldText(false);
        }
    }
}
