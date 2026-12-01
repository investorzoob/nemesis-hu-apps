package com.zubie.stingergauges;

import java.io.File;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;

/**
 * Issue markers adapted to what the head unit reports (ported from OBD Gauges v0.6). The OBD app's
 * markers need throttle-plate, boost, HPFP, AFR, timing and knock PIDs; here we only have pedal,
 * brake, speed, steering and the derived accel, so the markers flag driver/traction/limit events.
 */
public final class Events {
    private Events() { }

    public static final class Ev {
        public final float t; public final String type, msg; public final double[] snap;
        Ev(float t, String type, String msg, double[] snap) { this.t = t; this.type = type; this.msg = msg; this.snap = snap; }
    }

    public static final class Th {
        public final String key, type, label, unit; public final float def, step; public final boolean defOn;
        Th(String k, String ty, String l, float d, String u, float st, boolean on) { key = k; type = ty; label = l; def = d; unit = u; step = st; defOn = on; }
    }
    public static final Th PED_DROP = new Th("evPedDrop", "Pedal drop", "Pedal drops mid-pull by (in 0.5 s)", 25f, "%", 5f, true);
    public static final Th BRAKE = new Th("evBrake", "Brake in pull", "Brake applied during a pull, above", 10f, "%", 5f, true);
    public static final Th PLATEAU = new Th("evPlat", "Speed plateau", "Speed gains less than (in 1.5 s, pedal ≥ 90%)", 1.0f, "mph", 0.5f, true);
    public static final Th G_DIP = new Th("evGDip", "Accel dip", "Accel falls by (in 0.5 s, pedal ≥ 90%)", 0.20f, "g", 0.05f, false);
    public static final Th SPIN = new Th("evSpin", "Wheelspin?", "Speed rises faster than", 1.10f, "g", 0.05f, true);
    public static final Th STEER = new Th("evSteer", "Steering at WOT", "Steering beyond (pedal ≥ 90%, over 25 mph)", 90f, "°", 10f, true);
    public static final Th[] ALL = { PED_DROP, BRAKE, PLATEAU, G_DIP, SPIN, STEER };
    public static final int[] COLORS = { 0xFFFFB347, 0xFFFF5A4E, 0xFFC37DFF, 0xFF4DE0E0, 0xFFFF7AC8, 0xFFF2F2F2 };

    public static float v(Th th) { return Hub.prefs == null ? th.def : Hub.prefs.getFloat(th.key, th.def); }
    public static void set(Th th, float x) { Hub.prefs.edit().putFloat(th.key, Math.max(0, Math.round(x * 100) / 100f)).commit(); }
    public static boolean on(Th th) { return Hub.prefs == null ? th.defOn : Hub.prefs.getBoolean(th.key + "On", th.defOn); }
    public static void setOn(Th th, boolean b) { Hub.prefs.edit().putBoolean(th.key + "On", b).commit(); }
    public static void resetDefaults() { for (Th th : ALL) Hub.prefs.edit().remove(th.key).remove(th.key + "On").commit(); }
    public static int color(String type) { for (int i = 0; i < ALL.length; i++) if (ALL[i].type.equals(type)) return COLORS[i]; return 0xFFFFFFFF; }

    /** Stateful detector; feed samples in time order. Same code for live data and a loaded log. */
    public static final class Detector {
        private final ArrayDeque<double[]> win = new ArrayDeque<double[]>(); // [t, values...]
        private final HashMap<String, Float> lastFire = new HashMap<String, Float>();
        private float wotSince = Float.NaN;
        private final float[] th = new float[ALL.length];
        private final boolean[] en = new boolean[ALL.length];

        public Detector() { for (int i = 0; i < ALL.length; i++) { th[i] = v(ALL[i]); en[i] = on(ALL[i]); } }

        private static boolean ok(double x) { return !Double.isNaN(x); }

        private double[] past(float t, float back) {
            double[] best = null;
            for (double[] r : win) { if (r[0] <= t - back) best = r; else break; }
            return best != null ? best : win.peekFirst();
        }

        public void feed(float t, double[] v, List<Ev> out) {
            double[] row = new double[Sig.COUNT + 1];
            row[0] = t; System.arraycopy(v, 0, row, 1, Sig.COUNT);
            win.addLast(row);
            while (win.size() > 2 && win.peekFirst()[0] < t - 2.0) win.removeFirst();
            double ped = v[Sig.PEDAL], spd = v[Sig.SPEED], brk = v[Sig.BRAKE], g = v[Sig.GLONG], st = v[Sig.STEER];
            boolean wot = ok(ped) && ped >= 90;
            if (wot) { if (Float.isNaN(wotSince)) wotSince = t; }
            boolean settled = !Float.isNaN(wotSince) && t - wotSince >= 1.0f;
            String at = ok(spd) ? String.format(Locale.US, " at %.0f mph", spd) : "";
            double[] p05 = past(t, 0.5f);
            // pedal drop mid-pull (uses the pull state from before this sample)
            if (en[0] && settled && ok(ped) && p05 != null && ok(p05[1 + Sig.PEDAL]) && ok(spd) && spd >= 15) {
                double mx = -1;
                for (double[] r : win) if (r[0] >= t - 0.5f && ok(r[1 + Sig.PEDAL])) mx = Math.max(mx, r[1 + Sig.PEDAL]);
                if (mx >= 90 && mx - ped >= th[0]) fire(t, 0, "pdrop", String.format(Locale.US, "Pedal dropped %.0f→%.0f%%%s", mx, ped, at), v, out);
            }
            if (!wot && (!ok(ped) || ped < 70)) wotSince = Float.NaN;
            if (en[1] && ok(ped) && ped >= 80 && ok(brk) && brk >= th[1] && ok(spd) && spd >= 5)
                fire(t, 1, "brake", String.format(Locale.US, "Brake %.0f%% with pedal %.0f%%%s", brk, ped, at), v, out);
            if (en[2] && settled && ok(spd) && spd > 20 && spd < 155) {
                double[] p15 = past(t, 1.5f);
                if (p15 != null && t - p15[0] >= 1.4f && ok(p15[1 + Sig.SPEED]) && spd - p15[1 + Sig.SPEED] < th[2])
                    fire(t, 2, "plat", String.format(Locale.US, "Speed flat (+%.1f mph in 1.5 s) with pedal %.0f%%%s – limiter, traction control or shift hang?", spd - p15[1 + Sig.SPEED], ped, at), v, out);
            }
            if (en[3] && settled && ok(g) && p05 != null && ok(p05[1 + Sig.GLONG]) && p05[1 + Sig.GLONG] - g >= th[3])
                fire(t, 3, "gdip", String.format(Locale.US, "Accel fell %.2f→%.2f g%s (shift or torque cut?)", p05[1 + Sig.GLONG], g, at), v, out);
            if (en[4] && ok(g) && g >= th[4])
                fire(t, 4, "spin", String.format(Locale.US, "Speed rising at %.2f g%s – wheelspin? (speed comes from the wheels)", g, at), v, out);
            if (en[5] && wot && ok(spd) && spd >= 25 && ok(st) && Math.abs(st) >= th[5])
                fire(t, 5, "steer", String.format(Locale.US, "Steering %.0f° with pedal %.0f%%%s", st, ped, at), v, out);
        }

        private void fire(float t, int i, String key, String msg, double[] v, List<Ev> out) {
            Float lf = lastFire.get(key);
            if (lf != null && t - lf < 2f && t >= lf) return;
            lastFire.put(key, t);
            out.add(new Ev(t, ALL[i].type, msg, v.clone()));
        }
    }

    /** Scan a loaded log. */
    public static List<Ev> scan(float[] t, float[][] vals) {
        Detector d = new Detector();
        List<Ev> out = new ArrayList<Ev>();
        double[] buf = new double[Sig.COUNT];
        for (int i = 0; i < t.length; i++) { for (int c = 0; c < Sig.COUNT; c++) buf[c] = vals[c][i]; d.feed(t[i], buf, out); }
        return out;
    }

    static final int[] CSV_CH = { Sig.SPEED, Sig.PEDAL, Sig.BRAKE, Sig.STEER, Sig.GLONG, Sig.GEAR, Sig.WHP };

    public static File writeCsv(List<Ev> events, String name, float t0) throws IOException {
        StringBuilder b = new StringBuilder("t_s,type,description");
        for (int c : CSV_CH) b.append(',').append(Sig.CSV[c]);
        b.append('\n');
        for (Ev e : events) {
            b.append(String.format(Locale.US, "%.2f,%s,\"%s\"", e.t - t0, e.type, e.msg.replace('"', '\'')));
            for (int c : CSV_CH) b.append(',').append(Double.isNaN(e.snap[c]) ? "" : String.format(Locale.US, "%.2f", e.snap[c]));
            b.append('\n');
        }
        return Usb.write(name, b.toString());
    }

    /** Live list fed from the Hub thread. */
    public static final List<Ev> live = new ArrayList<Ev>();
    private static Detector det = new Detector();
    public static synchronized void reload() { det = new Detector(); }
    public static synchronized void clearLive() { synchronized (live) { live.clear(); } det = new Detector(); }
    static synchronized void feedLive(float t, double[] v) {
        synchronized (live) {
            det.feed(t, v, live);
            if (live.size() > 300) live.subList(0, live.size() - 300).clear();
        }
    }
}
