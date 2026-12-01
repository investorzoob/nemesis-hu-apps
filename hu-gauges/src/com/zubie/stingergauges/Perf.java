package com.zubie.stingergauges;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Performance timer from vehicle speed only (mph). Launch runs: 0-60, 0-100, 1/8 and 1/4 mile
 * ET + trap (distance integrated from speed). Roll run: 60-130. Crossing times are interpolated
 * between samples, so accuracy depends on how often the head unit refreshes speed.
 */
public final class Perf {
    public static final class Result {
        public String type; public long at; public boolean demo;
        public double zero60 = Double.NaN, zero100 = Double.NaN, eighthEt = Double.NaN, eighthTrap = Double.NaN,
                quarterEt = Double.NaN, quarterTrap = Double.NaN, sixty130 = Double.NaN,
                gps60 = Double.NaN, gpsQuarter = Double.NaN, gps130 = Double.NaN;
        public boolean rollout;
        JSONObject json() throws Exception {
            JSONObject o = new JSONObject();
            o.put("type", type); o.put("at", at); o.put("demo", demo);
            put(o, "z60", zero60); put(o, "z100", zero100); put(o, "e", eighthEt); put(o, "et", eighthTrap);
            put(o, "q", quarterEt); put(o, "qt", quarterTrap); put(o, "r", sixty130);
            put(o, "g60", gps60); put(o, "gq", gpsQuarter); put(o, "g130", gps130); o.put("ro", rollout);
            return o;
        }
        static void put(JSONObject o, String k, double v) throws Exception { if (!Double.isNaN(v)) o.put(k, v); }
        static Result from(JSONObject o) {
            Result r = new Result();
            r.type = o.optString("type"); r.at = o.optLong("at"); r.demo = o.optBoolean("demo");
            r.zero60 = o.optDouble("z60", Double.NaN); r.zero100 = o.optDouble("z100", Double.NaN);
            r.eighthEt = o.optDouble("e", Double.NaN); r.eighthTrap = o.optDouble("et", Double.NaN);
            r.quarterEt = o.optDouble("q", Double.NaN); r.quarterTrap = o.optDouble("qt", Double.NaN);
            r.sixty130 = o.optDouble("r", Double.NaN);
            r.gps60 = o.optDouble("g60", Double.NaN); r.gpsQuarter = o.optDouble("gq", Double.NaN); r.gps130 = o.optDouble("g130", Double.NaN);
            r.rollout = o.optBoolean("ro");
            return r;
        }
    }

    public enum State { MOVING, ARMED, RUNNING }
    public volatile State state = State.MOVING;
    public volatile boolean autoArm = true, manualArmed;
    public volatile float elapsed, distFt, peak;
    public volatile Result current, last;
    public volatile boolean rollActive;
    public volatile float rollElapsed;
    public final List<Result> history = new ArrayList<Result>();

    private float lastT = Float.NaN, lastV, stoppedSince = -1, runStart, t594 = Float.NaN, t1254 = Float.NaN, rollStart, rollPeak, tRoll = Float.NaN;
    /** Drag-strip style 1-ft rollout: the clock starts after the first foot of travel. */
    public static volatile boolean rollout;
    /** GPS cross-check tracker: results are attached to the speed-sensor result instead of stored. */
    private final boolean gps;
    public Perf() { this(false); }
    Perf(boolean gps) { this.gps = gps; }

    private float cross(float x, float t, float v) {
        if (v == lastV) return t;
        return lastT + (x - lastV) / (v - lastV) * (t - lastT);
    }

    public synchronized void arm() { manualArmed = true; }

    synchronized void feed(float t, float v, boolean demo) {
        if (Float.isNaN(lastT)) { lastT = t; lastV = v; return; }
        float dt = t - lastT;
        if (dt <= 0) return;
        boolean armAllowed = autoArm || manualArmed;
        switch (state) {
            case MOVING:
                if (v < 0.5f) { if (stoppedSince < 0) stoppedSince = t; if (t - stoppedSince > 1.0f && armAllowed) state = State.ARMED; }
                else stoppedSince = -1;
                break;
            case ARMED:
                if (v >= 0.5f) {
                    state = State.RUNNING; runStart = lastT; distFt = 0; peak = 0; t594 = Float.NaN; t1254 = Float.NaN; tRoll = Float.NaN;
                    Result r = new Result(); r.type = "launch"; r.at = System.currentTimeMillis(); r.demo = demo; current = r;
                    manualArmed = false;
                }
                break;
            default: break;
        }
        if (state == State.RUNNING && current != null) {
            Result r = current;
            float d0 = distFt;
            distFt += (lastV + v) / 2f * dt * 1.4666667f;
            if (v > peak) peak = v;
            if (Float.isNaN(tRoll) && d0 < 1 && distFt >= 1) tRoll = dCross(1, d0, t, dt);
            elapsed = t - runStart;
            if (Double.isNaN(r.zero60) && lastV < 60 && v >= 60) r.zero60 = cross(60, t, v) - runStart;
            if (Double.isNaN(r.zero100) && lastV < 100 && v >= 100) r.zero100 = cross(100, t, v) - runStart;
            if (Float.isNaN(t594) && d0 < 594 && distFt >= 594) t594 = dCross(594, d0, t, dt);
            if (Double.isNaN(r.eighthEt) && d0 < 660 && distFt >= 660) { float te = dCross(660, d0, t, dt); r.eighthEt = te - runStart; r.eighthTrap = 66f / (te - t594) / 1.4666667f; }
            if (Float.isNaN(t1254) && d0 < 1254 && distFt >= 1254) t1254 = dCross(1254, d0, t, dt);
            if (Double.isNaN(r.quarterEt) && d0 < 1320 && distFt >= 1320) { float te = dCross(1320, d0, t, dt); r.quarterEt = te - runStart; r.quarterTrap = 66f / (te - t1254) / 1.4666667f; }
            boolean gentle = Double.isNaN(r.zero60) && elapsed > 12f;
            boolean done = gentle || v < peak - 4f || v < 0.5f || (!Double.isNaN(r.quarterEt) && !Double.isNaN(r.zero100)) || elapsed > 35f;
            if (done) {
                if (!gentle && !Double.isNaN(r.zero60)) {
                    if (rollout && !Float.isNaN(tRoll)) {
                        double off = tRoll - runStart;
                        r.zero60 -= off; r.zero100 -= off; r.eighthEt -= off; r.quarterEt -= off; r.rollout = true;
                    }
                    add(r);
                }
                current = null; state = v < 0.5f ? (autoArm ? State.ARMED : State.MOVING) : State.MOVING; stoppedSince = -1;
            }
        }
        // rolling 60-130
        if (!rollActive && lastV < 60 && v >= 60 && state != State.RUNNING) { rollActive = true; rollStart = cross(60, t, v); rollPeak = v; }
        if (rollActive) {
            if (v > rollPeak) rollPeak = v;
            rollElapsed = t - rollStart;
            if (v >= 130) {
                Result r = new Result(); r.type = "roll"; r.at = System.currentTimeMillis(); r.demo = demo;
                r.sixty130 = cross(130, t, v) - rollStart; add(r); rollActive = false;
            } else if (v < 58 || v < rollPeak - 4) rollActive = false;
        }
        lastT = t; lastV = v;
    }

    private float dCross(float x, float d0, float t, float dt) { return lastT + (x - d0) / (distFt - d0) * dt; }

    private void add(Result r) {
        if (gps) { Hub.perf.attachGps(r); return; }
        history.add(0, r); last = r;
        Result pg = pendingGps;
        if (pg != null && pg.type.equals(r.type) && System.currentTimeMillis() - pg.at < 40000) { pendingGps = null; attachGps(pg); }
        save();
    }
    private volatile Result pendingGps;

    /** Attach a GPS cross-check result to the matching speed-sensor result from the last 40 s. */
    synchronized void attachGps(Result g) {
        long now = System.currentTimeMillis();
        for (Result r : history) {
            if (now - r.at > 40000) break;
            if (!r.type.equals(g.type)) continue;
            if (g.type.equals("launch")) { r.gps60 = g.zero60; r.gpsQuarter = g.quarterEt; } else r.gps130 = g.sixty130;
            save(); return;
        }
        pendingGps = g;
    }

    public synchronized void clear() { history.clear(); last = null; save(); }

    public Result best(String field) {
        Result b = null;
        for (Result r : history) {
            double v = get(r, field);
            if (Double.isNaN(v)) continue;
            if (b == null || v < get(b, field)) b = r;
        }
        return b;
    }

    public static double get(Result r, String f) {
        if ("z60".equals(f)) return r.zero60; if ("z100".equals(f)) return r.zero100;
        if ("e".equals(f)) return r.eighthEt; if ("q".equals(f)) return r.quarterEt; if ("r".equals(f)) return r.sixty130;
        return Double.NaN;
    }

    void save() {
        if (gps) return;
        try {
            JSONArray a = new JSONArray();
            for (int i = 0; i < Math.min(200, history.size()); i++) a.put(history.get(i).json());
            Hub.prefs.edit().putString("perf", a.toString()).commit();
        } catch (Exception ignored) { }
    }

    void load() {
        history.clear();
        try {
            JSONArray a = new JSONArray(Hub.prefs.getString("perf", "[]"));
            for (int i = 0; i < a.length(); i++) history.add(Result.from(a.getJSONObject(i)));
        } catch (Exception ignored) { }
        autoArm = Hub.prefs.getBoolean("autoarm", true);
        rollout = Hub.prefs.getBoolean("rollout", false);
    }

    String csv() {
        StringBuilder b = new StringBuilder("time,type,demo,rollout,0-60_s,0-100_s,eighth_et_s,eighth_trap_mph,quarter_et_s,quarter_trap_mph,60-130_s,gps_0-60_s,gps_quarter_s,gps_60-130_s\n");
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US);
        for (Result r : history) {
            b.append(f.format(new Date(r.at))).append(',').append(r.type).append(',').append(r.demo).append(',').append(r.rollout)
             .append(',').append(n(r.zero60)).append(',').append(n(r.zero100)).append(',').append(n(r.eighthEt))
             .append(',').append(n(r.eighthTrap)).append(',').append(n(r.quarterEt)).append(',').append(n(r.quarterTrap))
             .append(',').append(n(r.sixty130)).append(',').append(n(r.gps60)).append(',').append(n(r.gpsQuarter)).append(',').append(n(r.gps130)).append('\n');
        }
        return b.toString();
    }

    static String n(double v) { return Double.isNaN(v) ? "" : String.format(Locale.US, "%.2f", v); }
}
