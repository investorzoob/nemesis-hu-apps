package com.zubie.stingergauges;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;

/** Dyno settings (persisted). Defaults fit a 2022 Stinger 3.3TT RWD with driver and fuel. */
final class DynoCfg {
    private DynoCfg() { }
    /** Official 2022 US 8-speed ratios: GT-Line 2.5T vs GT1/GT2 3.3TT (Kia media). */
    static final float[] RATIOS_25T = { 3.964f, 2.468f, 1.610f, 1.176f, 1.000f, 0.832f, 0.652f, 0.565f };
    static final float[] RATIOS_33T = { 3.665f, 2.396f, 1.610f, 1.190f, 1.000f, 0.826f, 0.643f, 0.556f };
    static final String[] PROFILE_NAMES = {
        "2.5T RWD (GT-Line)", "2.5T AWD (GT-Line)", "3.3TT RWD (GT1/GT2)", "3.3TT AWD (GT1/GT2)"
    };
    /** 0=2.5T RWD, 1=2.5T AWD, 2=3.3TT RWD, 3=3.3TT AWD. */
    static int profile = 2;
    static float massLb = 4029, cd = 0.30f, areaM2 = 2.14f, crr = 0.012f, lossPct = 15, altitudeFt = 600, finalDrive = 3.538f, tireIn = 26.0f;
    static int smoothing = 2, gear = 0; // gear 0 = not entered: x axis is speed
    static boolean showCrank = true, sae = true;
    static float[] RATIOS = RATIOS_33T.clone();

    /** Curb + 200 lb driver/fuel. 2.5T AWD curb is estimated; others from published 2022 US curb weights. */
    static float defaultMass(int id) {
        switch (id) {
            case 0: return 3811f; // 3611 + 200
            case 1: return 4014f; // 3814 est. + 200
            case 2: return 4029f; // 3829 + 200
            default: return 4223f; // 4023 + 200
        }
    }

    static void applyProfile(int id) {
        profile = Math.max(0, Math.min(3, id));
        massLb = defaultMass(profile);
        System.arraycopy(profile <= 1 ? RATIOS_25T : RATIOS_33T, 0, RATIOS, 0, 8);
        finalDrive = 3.538f;
        tireIn = 26.0f;
        cd = 0.30f;
        areaM2 = 2.14f;
        crr = 0.012f;
        lossPct = 15;
        save();
    }

    static void load() {
        android.content.SharedPreferences p = Hub.prefs;
        profile = p.getInt("dyProfile", 2);
        if (profile < 0 || profile > 3) profile = 2;
        System.arraycopy(profile <= 1 ? RATIOS_25T : RATIOS_33T, 0, RATIOS, 0, 8);
        massLb = p.getFloat("dyMass", defaultMass(profile)); cd = p.getFloat("dyCd", 0.30f); areaM2 = p.getFloat("dyArea", 2.14f); crr = p.getFloat("dyCrr", 0.012f);
        lossPct = p.getFloat("dyLoss", 15); altitudeFt = p.getFloat("dyAlt", 600); finalDrive = p.getFloat("dyFinal", 3.538f); tireIn = p.getFloat("dyTire", 26f);
        smoothing = p.getInt("dySmooth", 2); gear = p.getInt("dyGear", 0); showCrank = p.getBoolean("dyCrank", true); sae = p.getBoolean("dySae", true);
    }
    static void save() {
        Hub.prefs.edit().putFloat("dyMass", massLb).putFloat("dyCd", cd).putFloat("dyArea", areaM2).putFloat("dyCrr", crr)
                .putFloat("dyLoss", lossPct).putFloat("dyAlt", altitudeFt).putFloat("dyFinal", finalDrive).putFloat("dyTire", tireIn)
                .putInt("dySmooth", smoothing).putInt("dyGear", gear).putBoolean("dyCrank", showCrank).putBoolean("dySae", sae)
                .putInt("dyProfile", profile).commit();
    }
    static void reset() {
        for (String k : new String[] { "dyMass", "dyCd", "dyArea", "dyCrr", "dyLoss", "dyAlt", "dyFinal", "dyTire", "dySmooth", "dyGear", "dyCrank", "dySae", "dyProfile" }) Hub.prefs.edit().remove(k).commit();
        applyProfile(2);
    }
    /** Standard-atmosphere pressure at the set altitude, kPa. */
    static float baroKpa() { double h = altitudeFt * 0.3048; return (float) (101.325 * Math.pow(1 - 2.25577e-5 * h, 5.25588)); }
    static double massKg() { return massLb * 0.45359237; }
    /** Engine rpm for a speed in the entered gear. */
    static double rpm(double mph, int g) { return mph * 336.0 * RATIOS[Math.max(1, Math.min(8, g)) - 1] * finalDrive / tireIn; }
}

/** One recorded pull. */
final class DynoRun {
    final File file; final String name; final int gear; final boolean demo; final long at; final float outF;
    final float[] t, mph, pedal;
    DynoRun(File f, String n, int g, boolean d, long at, float outF, float[] t, float[] mph, float[] pedal) {
        file = f; name = n; gear = g; demo = d; this.at = at; this.outF = outF; this.t = t; this.mph = mph; this.pedal = pedal;
    }
    static File dir() { File d = new File(Hub.filesDir, "dyno"); d.mkdirs(); return d; }

    void save() throws Exception {
        FileWriter w = new FileWriter(file);
        w.write("# name=" + name + ";gear=" + gear + ";demo=" + demo + ";at=" + at + ";out_f=" + outF + "\n");
        w.write("t_s,speed_mph,pedal_pct\n");
        for (int i = 0; i < t.length; i++) w.write(String.format(Locale.US, "%.3f,%.3f,%.1f\n", t[i], mph[i], pedal[i]));
        w.close();
    }

    static DynoRun load(File f) {
        try {
            BufferedReader r = new BufferedReader(new FileReader(f));
            String meta = r.readLine(); r.readLine();
            HashMap<String, String> m = new HashMap<String, String>();
            for (String kv : meta.substring(1).trim().split(";")) { int i = kv.indexOf('='); if (i > 0) m.put(kv.substring(0, i), kv.substring(i + 1)); }
            List<float[]> rows = new ArrayList<float[]>();
            String line;
            while ((line = r.readLine()) != null) {
                String[] p = line.split(",");
                if (p.length >= 3) rows.add(new float[] { Float.parseFloat(p[0]), Float.parseFloat(p[1]), Float.parseFloat(p[2]) });
            }
            r.close();
            float[] t = new float[rows.size()], v = new float[rows.size()], pd = new float[rows.size()];
            for (int i = 0; i < rows.size(); i++) { t[i] = rows.get(i)[0]; v[i] = rows.get(i)[1]; pd[i] = rows.get(i)[2]; }
            return new DynoRun(f, m.containsKey("name") ? m.get("name") : f.getName(), parseInt(m.get("gear")), "true".equals(m.get("demo")),
                    m.containsKey("at") ? Long.parseLong(m.get("at")) : f.lastModified(), m.containsKey("out_f") ? Float.parseFloat(m.get("out_f")) : Float.NaN, t, v, pd);
        } catch (Exception e) { return null; }
    }
    private static int parseInt(String s) { try { return Integer.parseInt(s); } catch (Exception e) { return 0; } }

    static List<DynoRun> all() {
        File[] fs = dir().listFiles();
        List<File> l = new ArrayList<File>(fs == null ? Collections.<File>emptyList() : Arrays.asList(fs));
        Collections.sort(l, Collections.reverseOrder());
        List<DynoRun> out = new ArrayList<DynoRun>();
        for (File f : l) if (f.getName().endsWith(".csv")) { DynoRun r = load(f); if (r != null) out.add(r); }
        return out;
    }
}

/** Arms, detects a full-throttle pull, records speed + pedal, saves a DynoRun. Fed from the Hub thread. */
final class DynoRecorder {
    enum State { IDLE, ARMED, RECORDING }
    volatile State state = State.IDLE;
    volatile String message = "Tap Arm, then do a full-throttle pull, ideally in one gear (paddles / manual mode).";
    volatile DynoRun lastRun;
    private final ArrayList<float[]> buf = new ArrayList<float[]>();
    private float t0, belowSince = Float.NaN, outSum; private int outN;
    int samples() { return buf.size(); }

    synchronized void arm() {
        state = State.ARMED;
        int g = DynoCfg.gear;
        if (Hub.demo && Hub.source instanceof DemoSource) {
            ((DemoSource) Hub.source).requestPull(g == 0 ? 3 : g);
            message = "ARMED (demo): the car rolls in " + ord(g == 0 ? 3 : g) + " gear at ~1700 rpm, then pulls to the rev limit.";
        } else message = "ARMED: hold one gear" + (g > 0 ? " (" + ord(g) + ")" : "") + " at low revs, then floor it. Lift at the limiter.";
    }
    synchronized void disarm() {
        if (Hub.demo && Hub.source instanceof DemoSource) ((DemoSource) Hub.source).cancelPull();
        state = State.IDLE; buf.clear(); message = "Disarmed.";
    }
    static String ord(int g) { return g + (g == 1 ? "st" : g == 2 ? "nd" : g == 3 ? "rd" : "th"); }

    synchronized void feed(float t, double mph, double pedal, double outF) {
        if (state == State.IDLE || Double.isNaN(mph) || Double.isNaN(pedal)) return;
        if (state == State.ARMED) {
            if (pedal >= 90 && mph >= 5) { state = State.RECORDING; buf.clear(); t0 = t; belowSince = Float.NaN; outSum = 0; outN = 0; message = "RECORDING…"; }
            else return;
        }
        buf.add(new float[] { t - t0, (float) mph, (float) pedal });
        if (!Double.isNaN(outF)) { outSum += outF; outN++; }
        if (pedal < 80) { if (Float.isNaN(belowSince)) belowSince = t; if (t - belowSince >= 0.3f) finish(); }
        else belowSince = Float.NaN;
        if (state == State.RECORDING && t - t0 > 40) finish();
    }

    private void finish() {
        int end = buf.size();
        while (end > 0 && buf.get(end - 1)[2] < 85) end--;
        float lo = Float.MAX_VALUE, hi = 0;
        for (int i = 0; i < end; i++) { lo = Math.min(lo, buf.get(i)[1]); hi = Math.max(hi, buf.get(i)[1]); }
        if (end < 10 || hi - lo < 15) {
            state = State.ARMED; buf.clear();
            message = String.format(Locale.US, "Pull too short (%.0f mph gained). Still armed – try a longer pull.", Math.max(0, hi - lo));
            return;
        }
        float[] t = new float[end], v = new float[end], p = new float[end];
        for (int i = 0; i < end; i++) { t[i] = buf.get(i)[0]; v[i] = buf.get(i)[1]; p[i] = buf.get(i)[2]; }
        String stamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
        int n = DynoRun.all().size() + 1;
        DynoRun run = new DynoRun(new File(DynoRun.dir(), "dyno_" + stamp + ".csv"), "Run " + n + (DynoCfg.gear > 0 ? " · " + ord(DynoCfg.gear) : "") + (Hub.demo ? " (demo)" : ""),
                DynoCfg.gear, Hub.demo, System.currentTimeMillis(), outN > 0 ? outSum / outN : Float.NaN, t, v, p);
        try { run.save(); } catch (Exception e) { message = "Could not save run: " + e.getMessage(); state = State.IDLE; return; }
        lastRun = run; state = State.IDLE; buf.clear();
        message = String.format(Locale.US, "Saved %s: %.0f–%.0f mph in %.1f s.", run.name, lo, hi, t[end - 1]);
        DynoMath.selectNew(run);
    }
}

/** Processed curve for one run. x is rpm (gear entered) or mph. */
final class DynoCurve {
    final DynoRun run; final boolean rpmAxis; final float[] x, whp, wtq, chp, ctq; final float cf, peakWhp, peakWhpX, peakTq, peakTqX;
    DynoCurve(DynoRun r, boolean rpm, float[] x, float[] whp, float[] wtq, float[] chp, float[] ctq, float cf) {
        run = r; rpmAxis = rpm; this.x = x; this.whp = whp; this.wtq = wtq; this.chp = chp; this.ctq = ctq; this.cf = cf;
        int bi = -1, ti = -1;
        for (int i = 0; i < x.length; i++) {
            if (!Float.isNaN(whp[i]) && (bi < 0 || whp[i] > whp[bi])) bi = i;
            if (!Float.isNaN(wtq[i]) && (ti < 0 || wtq[i] > wtq[ti])) ti = i;
        }
        peakWhp = bi < 0 ? Float.NaN : whp[bi]; peakWhpX = bi < 0 ? Float.NaN : x[bi];
        peakTq = ti < 0 ? Float.NaN : wtq[ti]; peakTqX = ti < 0 ? Float.NaN : x[ti];
    }
}

/**
 * Physics ("road dyno") method: wheel power = (m·a + ½·ρ·Cd·A·v² + Crr·m·g)·v, from speed alone.
 * Acceleration comes from a local linear fit of speed (the head unit sends 0.5 km/h steps).
 * Torque needs engine rpm, which the head unit doesn't have: if you enter the gear you held, rpm is
 * computed from speed, gear ratio, final drive and tire size; otherwise the x axis is speed.
 */
final class DynoMath {
    private DynoMath() { }
    static final float[] WINDOW_S = { 0.3f, 0.6f, 1.0f, 1.5f };
    static final String[] SMOOTH = { "Smoothing 0.3 s", "Smoothing 0.6 s", "Smoothing 1.0 s", "Smoothing 1.5 s" };

    static final List<String> selected = new ArrayList<String>();
    static void loadSel() { selected.clear(); for (String s : Hub.prefs.getString("dySel", "").split("\\|")) if (s.length() > 0) selected.add(s); }
    static void saveSel() { StringBuilder b = new StringBuilder(); for (String s : selected) { if (b.length() > 0) b.append('|'); b.append(s); } Hub.prefs.edit().putString("dySel", b.toString()).commit(); }
    static void selectNew(DynoRun r) { selected.add(r.file.getName()); while (selected.size() > 4) selected.remove(0); saveSel(); }

    /** SAE J1349 (dry air approximation). */
    static float sae(float baroKpa, float tempF) {
        double tc = (tempF - 32) * 5 / 9.0;
        return (float) (1.18 * (99.0 / baroKpa) * Math.sqrt((tc + 273) / 298.0) - 0.18);
    }

    static DynoCurve process(DynoRun r) {
        int n = r.t.length;
        float hw = WINDOW_S[Math.max(0, Math.min(3, DynoCfg.smoothing))] / 2;
        double m = DynoCfg.massKg(), baro = DynoCfg.baroKpa();
        float tempF = Float.isNaN(r.outF) ? 77f : r.outF;
        double rho = baro * 1000 / (287.05 * ((tempF - 32) * 5 / 9.0 + 273.15));
        float cf = DynoCfg.sae ? sae((float) baro, tempF) : 1f;
        double loss = DynoCfg.lossPct / 100.0;
        boolean rpmAxis = r.gear > 0 || DynoCfg.gear > 0;
        int gear = r.gear > 0 ? r.gear : DynoCfg.gear;
        float[] vs = new float[n], ph = new float[n];
        int a0 = 0, a1 = 0;
        for (int i = 0; i < n; i++) {
            while (r.t[a0] < r.t[i] - hw) a0++;
            while (a1 < n - 1 && r.t[a1 + 1] <= r.t[i] + hw) a1++;
            double st = 0, sv = 0, stt = 0, stv = 0; int k = 0;
            for (int j = a0; j <= a1; j++) { double tt = r.t[j] - r.t[i], vv = r.mph[j] * 0.44704; st += tt; sv += vv; stt += tt * tt; stv += tt * vv; k++; }
            double den = k * stt - st * st;
            double slope = k >= 3 && den > 1e-9 ? (k * stv - st * sv) / den : Double.NaN;
            double v = k > 0 ? (sv - slope * st) / k : r.mph[i] * 0.44704; // fitted value at t_i
            vs[i] = (float) (v / 0.44704);
            double f = m * slope + 0.5 * rho * DynoCfg.cd * DynoCfg.areaM2 * v * v + DynoCfg.crr * m * 9.81;
            ph[i] = Double.isNaN(slope) || r.pedal[i] < 85 ? Float.NaN : (float) (f * v / 745.7 * cf);
        }
        // bin: 100 rpm or 2 mph
        float bin = rpmAxis ? 100 : 2;
        float lo = Float.MAX_VALUE, hi = -Float.MAX_VALUE;
        float[] xs = new float[n];
        for (int i = 0; i < n; i++) { xs[i] = rpmAxis ? (float) DynoCfg.rpm(vs[i], gear) : vs[i]; if (!Float.isNaN(ph[i])) { lo = Math.min(lo, xs[i]); hi = Math.max(hi, xs[i]); } }
        if (lo == Float.MAX_VALUE) return new DynoCurve(r, rpmAxis, new float[0], new float[0], new float[0], new float[0], new float[0], cf);
        List<float[]> pts = new ArrayList<float[]>();
        for (float b = (float) Math.floor(lo / bin) * bin; b <= hi; b += bin) {
            double s = 0; int k = 0;
            for (int i = 0; i < n; i++) if (!Float.isNaN(ph[i]) && xs[i] >= b - bin / 2 && xs[i] < b + bin / 2) { s += ph[i]; k++; }
            if (k > 0) pts.add(new float[] { b, (float) (s / k) });
        }
        int q = pts.size();
        float[] x = new float[q], whp = new float[q], wtq = new float[q], chp = new float[q], ctq = new float[q];
        for (int i = 0; i < q; i++) {
            x[i] = pts.get(i)[0]; whp[i] = Math.max(0, pts.get(i)[1]);
            wtq[i] = rpmAxis && x[i] > 0 ? whp[i] * 5252f / x[i] : Float.NaN;
            chp[i] = (float) (whp[i] / (1 - loss)); ctq[i] = (float) (wtq[i] / (1 - loss));
        }
        return new DynoCurve(r, rpmAxis, x, whp, wtq, chp, ctq, cf);
    }

    static List<DynoCurve> selectedCurves() {
        List<DynoCurve> out = new ArrayList<DynoCurve>();
        List<DynoRun> runs = new ArrayList<DynoRun>();
        for (DynoRun r : DynoRun.all()) if (selected.contains(r.file.getName())) runs.add(r);
        Collections.sort(runs, new Comparator<DynoRun>() { public int compare(DynoRun a, DynoRun b) { return a.at < b.at ? -1 : a.at > b.at ? 1 : 0; } });
        for (DynoRun r : runs) { try { DynoCurve c = process(r); if (c.x.length > 1) out.add(c); } catch (Exception ignored) { } }
        return out;
    }

    static String csv(List<DynoCurve> curves) {
        StringBuilder b = new StringBuilder(String.format(Locale.US, "# method=physics;mass_lb=%.0f;cd=%.3f;area_m2=%.2f;crr=%.4f;loss_pct=%.0f;altitude_ft=%.0f;final=%.2f;tire_in=%.1f;sae=%s\n",
                DynoCfg.massLb, DynoCfg.cd, DynoCfg.areaM2, DynoCfg.crr, DynoCfg.lossPct, DynoCfg.altitudeFt, DynoCfg.finalDrive, DynoCfg.tireIn, DynoCfg.sae));
        b.append("run,gear,x,x_unit,whp,wheel_tq_lbft,crank_hp_est,crank_tq_est_lbft,correction_factor\n");
        for (DynoCurve c : curves) for (int i = 0; i < c.x.length; i++)
            b.append(c.run.name).append(',').append(c.run.gear).append(',').append(String.format(Locale.US, "%.0f", c.x[i])).append(',').append(c.rpmAxis ? "rpm" : "mph")
             .append(',').append(f1(c.whp[i])).append(',').append(f1(c.wtq[i])).append(',').append(f1(c.chp[i])).append(',').append(f1(c.ctq[i]))
             .append(',').append(String.format(Locale.US, "%.3f", c.cf)).append('\n');
        return b.toString();
    }
    static String f1(float v) { return Float.isNaN(v) ? "" : String.format(Locale.US, "%.1f", v); }
}
