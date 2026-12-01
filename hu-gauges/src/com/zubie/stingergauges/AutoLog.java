package com.zubie.stingergauges;

import java.io.File;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.Locale;

/**
 * Pedal-triggered auto-log (ported from OBD Gauges v0.6). Keeps a rolling pre-trigger buffer; starts
 * when the accelerator pedal stays at or above the start threshold for the hold time (and the car is
 * over the optional minimum speed); stops when the pedal stays under the stop threshold for the post
 * time, or at the max length. Each pull is its own CSV named with date/time and peak values.
 */
public final class AutoLog {
    private AutoLog() { }
    public static final class Cfg {
        public final String key, label, unit; public final float def, min, max, step;
        Cfg(String k, String l, float d, String u, float mn, float mx, float st) { key = k; label = l; def = d; unit = u; min = mn; max = mx; step = st; }
    }
    public static final Cfg START = new Cfg("alStart", "Start when pedal ≥", 80f, "%", 5f, 100f, 5f);
    public static final Cfg HOLD = new Cfg("alHold", "…held for at least", 0.3f, "s", 0f, 5f, 0.1f);
    public static final Cfg PRE = new Cfg("alPre", "Pre-trigger buffer", 3f, "s", 0f, 30f, 1f);
    public static final Cfg STOP = new Cfg("alStop", "Stop when pedal <", 30f, "%", 0f, 95f, 5f);
    public static final Cfg POST = new Cfg("alPost", "…for (post-trigger time)", 3f, "s", 0f, 30f, 0.5f);
    public static final Cfg MINSPD = new Cfg("alMinSpd", "Minimum speed to start (0 = off)", 0f, "mph", 0f, 150f, 5f);
    public static final Cfg MAXLEN = new Cfg("alMax", "Max log length", 120f, "s", 5f, 1800f, 10f);
    public static final Cfg[] ALL = { START, HOLD, PRE, STOP, POST, MINSPD, MAXLEN };

    public static float v(Cfg c) { return Hub.prefs.getFloat(c.key, c.def); }
    public static void set(Cfg c, float x) { Hub.prefs.edit().putFloat(c.key, Math.max(c.min, Math.min(c.max, Math.round(x * 100) / 100f))).commit(); }
    public static void resetDefaults() { for (Cfg c : ALL) Hub.prefs.edit().remove(c.key).commit(); }

    public static boolean on() { return Hub.prefs.getBoolean("alOn", true); }
    public static void setOn(boolean x) { Hub.prefs.edit().putBoolean("alOn", x).commit(); if (!x) stop("turned off"); }

    private static final ArrayDeque<double[]> pre = new ArrayDeque<double[]>();
    private static CsvLog w;
    private static volatile boolean recording;
    private static float recStart, t0, aboveSince = Float.NaN, belowSince = Float.NaN;
    private static double pkMph, pkG, pkWhp;
    public static volatile String lastSaved;
    public static volatile int count;

    public static boolean recording() { return recording; }
    public static float elapsed(float now) { return recording ? now - recStart : 0; }

    public static String triggerSource() {
        if (Hub.demo) return "Demo: simulated accelerator pedal";
        if (Hub.ok[Sig.PEDAL]) return "Accelerator pedal (" + Hub.via[Sig.PEDAL] + ")";
        return "Accelerator pedal not reported yet; auto-log can't trigger without it";
    }

    /** Called every sample from the Hub thread. v = every channel, NaN when not reported. */
    static synchronized void feed(float t, double[] v) {
        if (!on()) { pre.clear(); return; }
        double p = v[Sig.PEDAL];
        if (!recording) {
            double[] row = new double[Sig.COUNT + 1];
            row[0] = t; System.arraycopy(v, 0, row, 1, Sig.COUNT);
            pre.addLast(row);
            float keep = v(PRE);
            while (!pre.isEmpty() && pre.peekFirst()[0] < t - keep) pre.removeFirst();
            double spd = v[Sig.SPEED];
            boolean spdOk = v(MINSPD) <= 0 || (!Double.isNaN(spd) && spd >= v(MINSPD));
            if (!Double.isNaN(p) && p >= v(START) && spdOk) {
                if (Float.isNaN(aboveSince)) aboveSince = t;
                if (t - aboveSince >= v(HOLD)) begin(t);
            } else aboveSince = Float.NaN;
        } else {
            write(t, v);
            if (Double.isNaN(p) || p < v(STOP)) { if (Float.isNaN(belowSince)) belowSince = t; if (t - belowSince >= v(POST)) stop("pedal released"); }
            else belowSince = Float.NaN;
            if (recording && t - recStart >= v(MAXLEN)) stop("max length");
        }
    }

    private static void write(float t, double[] v) {
        try { w.row(t - t0, v); } catch (IOException e) { stop("write error"); return; }
        if (!Double.isNaN(v[Sig.SPEED])) pkMph = Math.max(pkMph, v[Sig.SPEED]);
        if (!Double.isNaN(v[Sig.GLONG])) pkG = Math.max(pkG, v[Sig.GLONG]);
        if (!Double.isNaN(v[Sig.WHP])) pkWhp = Math.max(pkWhp, v[Sig.WHP]);
    }

    private static void begin(float t) {
        try {
            File dir = Hub.logger.dir();
            w = new CsvLog(new File(dir, "pull_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date()) + "_rec.csv"));
        } catch (Exception e) { w = null; return; }
        pkMph = pkG = pkWhp = 0;
        t0 = pre.isEmpty() ? t : (float) pre.peekFirst()[0];
        recording = true; recStart = t; belowSince = Float.NaN; aboveSince = Float.NaN;
        double[] v = new double[Sig.COUNT];
        for (double[] row : pre) { System.arraycopy(row, 1, v, 0, Sig.COUNT); write((float) row[0], v); }
        pre.clear();
    }

    public static synchronized void stop(String why) {
        if (!recording) return;
        recording = false;
        CsvLog l = w; w = null;
        if (l == null) return;
        l.close();
        String base = l.file.getName().replace("_rec.csv", "");
        String name = base + String.format(Locale.US, "_pk_%.0fmph_%.2fg", pkMph, pkG) + (pkWhp > 0 ? String.format(Locale.US, "_%.0fwhp", pkWhp) : "")
                + (Hub.demo ? "_demo" : "") + ".csv";
        File dest = new File(l.file.getParentFile(), name);
        File out = l.file.renameTo(dest) ? dest : l.file;
        lastSaved = out.getName() + " (" + why + ")";
        count++;
    }
}
