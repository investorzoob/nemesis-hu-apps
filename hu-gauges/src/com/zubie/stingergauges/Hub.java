package com.zubie.stingergauges;

import android.content.Context;
import android.content.SharedPreferences;

/** Central state: sampling thread, history buffers, derived channels, logging, perf timer, trip stats. */
public final class Hub {
    private Hub() { }
    public static final int HIST_SEC = 120;
    public static volatile int hz = 20;
    public static final int HIST = 20 * HIST_SEC;

    public static SharedPreferences prefs;
    public static final Calib cal = new Calib();
    public static volatile boolean demo;
    public static volatile Source source;
    public static final double[] now = new double[Sig.COUNT];
    public static final boolean[] ok = new boolean[Sig.COUNT];
    public static final double[] raw = new double[Sig.COUNT];
    public static final String[] via = new String[Sig.COUNT];
    // self-test stats
    public static final int[] changesLastSec = new int[Sig.COUNT];
    public static final long[] lastChange = new long[Sig.COUNT];
    private static final int[] changeCounter = new int[Sig.COUNT];
    private static final double[] prevRaw = new double[Sig.COUNT];
    public static volatile int pollsLastSec;
    private static int pollCounter;
    private static long secStart;

    // history ring
    public static final float[][] hist = new float[Sig.COUNT][HIST];
    public static final float[] histT = new float[HIST];
    public static volatile int histCount;
    public static int histIndex(int i) { return ((i % HIST) + HIST) % HIST; }

    // trip
    public static volatile double tripMi, tripMaxMph, tripMaxG, tripMinG, tripMaxLat, tripMovingSec, tripSec, tripOdoStart = Double.NaN;

    public static final Logger logger = new Logger();
    public static final Perf perf = new Perf();
    static final Perf gpsPerf = new Perf(true);
    static final DynoRecorder dyno = new DynoRecorder();
    public static java.io.File filesDir;
    private static double lastGps = Double.NaN;
    private static float lastGpsT = -10;
    public static volatile boolean autoLog;

    private static Thread thread;
    private static volatile boolean running;
    private static long t0;
    private static final double[] gBufT = new double[64];
    private static final double[] gBufV = new double[64];
    private static int gN;
    private static double longG, lastSpeedMs = Double.NaN;

    public static synchronized void start(Context c) {
        if (prefs == null) {
            prefs = c.getApplicationContext().getSharedPreferences("hugauges", Context.MODE_PRIVATE);
            cal.load(prefs);
            demo = prefs.getBoolean("demo", false);
            autoLog = prefs.getBoolean("autolog", true);
            hz = prefs.getInt("hz", 20);
            perf.load();
            gpsPerf.autoArm = true;
            Layouts.load();
            DynoCfg.load();
            DynoMath.loadSel();
        }
        filesDir = c.getApplicationContext().getFilesDir();
        logger.init(c);
        CarPower.init(c);
        if (!CarPower.asleep) { GpsSpeed.start(c); DatcOutsideTemp.start(c); }
        if (source == null) source = demo ? new DemoSource() : new VehicleSource(c);
        if (thread != null && thread.isAlive()) return;
        running = true;
        t0 = System.currentTimeMillis();
        secStart = t0;
        thread = new Thread(new Runnable() { public void run() { loop(); } }, "hub");
        thread.start();
    }

    public static synchronized void setDemo(Context c, boolean d) {
        demo = d;
        prefs.edit().putBoolean("demo", d).commit();
        Source old = source;
        source = d ? new DemoSource() : new VehicleSource(c);
        if (old != null) old.close();
        resetTrip();
    }

    public static void resetTrip() {
        tripMi = tripMaxMph = tripMaxG = tripMinG = tripMaxLat = tripMovingSec = tripSec = 0;
        tripOdoStart = Double.NaN;
    }

    private static void loop() {
        Sample s = new Sample();
        long lastTick = System.currentTimeMillis();
        while (running) {
            long period = 1000L / Math.max(1, hz);
            long start = System.currentTimeMillis();
            s.reset();
            try { source.poll(s, cal); } catch (Throwable ignored) { }
            double dt = (start - lastTick) / 1000.0;
            lastTick = start;
            float t = (start - t0) / 1000f;
            derive(s, t, dt);
            stats(s, start);
            System.arraycopy(s.val, 0, now, 0, Sig.COUNT);
            System.arraycopy(s.ok, 0, ok, 0, Sig.COUNT);
            System.arraycopy(s.raw, 0, raw, 0, Sig.COUNT);
            System.arraycopy(s.via, 0, via, 0, Sig.COUNT);
            int i = histIndex(histCount);
            histT[i] = t;
            for (int c = 0; c < Sig.COUNT; c++) hist[c][i] = (float) s.val[c];
            histCount++;
            double[] v = new double[Sig.COUNT];
            for (int c = 0; c < Sig.COUNT; c++) v[c] = s.ok[c] ? s.val[c] : Double.NaN;
            double mph = v[Sig.SPEED];
            if (!Double.isNaN(mph)) perf.feed(t, (float) mph, demo);
            double g = v[Sig.GPS];
            if (!Double.isNaN(g) && (g != lastGps || t - lastGpsT > 1.5f)) { lastGps = g; lastGpsT = t; gpsPerf.feed(t, (float) g, demo); }
            if (autoLog && !Double.isNaN(mph)) logger.autoTick(mph, start);
            logger.write(t, v);
            try { AutoLog.feed(t, v); } catch (Throwable ignored) { }
            try { Events.feedLive(t, v); } catch (Throwable ignored) { }
            try { dyno.feed(t, mph, v[Sig.PEDAL], v[Sig.OUTTEMP]); } catch (Throwable ignored) { }
            try { ThemeSwap.check(v[Sig.DMODE], s.ok[Sig.DMODE], start); } catch (Throwable ignored) { }
            // v0.11: let the head unit and the car sleep after ignition off (see CarPower)
            CarPower.feed(s.ok[Sig.SPEED] || s.ok[Sig.GEAR] || s.ok[Sig.ODO], v[Sig.SPEED]);
            if (CarPower.asleep && logger.recording()) logger.stop();
            long sleep = period - (System.currentTimeMillis() - start);
            try { CarPower.pause(sleep); } catch (InterruptedException ignored) { }
        }
    }

    private static void derive(Sample s, float t, double dt) {
        if (s.ok[Sig.SPEED]) {
            double ms = s.val[Sig.SPEED] / Sig.KMH_TO_MPH / 3.6;
            // longitudinal g: linear fit over the last ~0.6 s, then smoothing
            gBufT[gN % 64] = t; gBufV[gN % 64] = ms; gN++;
            int n = 0; double st = 0, sv = 0, stt = 0, stv = 0;
            for (int k = 0; k < Math.min(gN, 64); k++) {
                int idx = (gN - 1 - k) % 64;
                if (t - gBufT[idx] > 0.6) break;
                n++; st += gBufT[idx]; sv += gBufV[idx]; stt += gBufT[idx] * gBufT[idx]; stv += gBufT[idx] * gBufV[idx];
            }
            double den = n * stt - st * st;
            double slope = (n >= 3 && den > 1e-9) ? (n * stv - st * sv) / den : 0;
            longG += (slope / 9.81 - longG) * 0.35;
            s.val[Sig.GLONG] = longG; s.ok[Sig.GLONG] = true; s.via[Sig.GLONG] = "d(speed)/dt";
            // live wheel power estimate, same physics as the Dyno tab
            double m = DynoCfg.massKg();
            double tempC = s.ok[Sig.OUTTEMP] ? (s.val[Sig.OUTTEMP] - 32) * 5 / 9.0 : 25;
            double rho = DynoCfg.baroKpa() * 1000 / (287.05 * (tempC + 273.15));
            double force = m * longG * 9.81 + 0.5 * rho * DynoCfg.cd * DynoCfg.areaM2 * ms * ms + (ms > 0.3 ? DynoCfg.crr * m * 9.81 : 0);
            boolean pedalOn = !s.ok[Sig.PEDAL] || s.val[Sig.PEDAL] > 3;
            s.val[Sig.WHP] = pedalOn ? Math.max(0, force * ms / 745.7) : 0; s.ok[Sig.WHP] = true; s.via[Sig.WHP] = "(m·a + drag + rolling)·v";
            if (s.ok[Sig.STEER]) {
                double wheelRad = Math.toRadians(s.val[Sig.STEER] / Math.max(1, cal.steerRatio));
                double lat = ms * ms * Math.tan(wheelRad) / Math.max(1, cal.wheelbaseM) / 9.81;
                lat = Math.max(-1.5, Math.min(1.5, lat));
                s.val[Sig.GLAT] = lat; s.ok[Sig.GLAT] = true; s.via[Sig.GLAT] = "speed² · steer / wheelbase";
                if (Math.abs(lat) > tripMaxLat) tripMaxLat = Math.abs(lat);
            }
            if (!Double.isNaN(lastSpeedMs) && dt > 0 && dt < 1) {
                tripMi += (ms + lastSpeedMs) / 2 * dt / 1609.344;
                tripSec += dt;
                if (ms > 0.5) tripMovingSec += dt;
            }
            lastSpeedMs = ms;
            if (s.val[Sig.SPEED] > tripMaxMph) tripMaxMph = s.val[Sig.SPEED];
            if (longG > tripMaxG) tripMaxG = longG;
            if (longG < tripMinG) tripMinG = longG;
        }
        if (s.ok[Sig.ODO] && Double.isNaN(tripOdoStart)) tripOdoStart = s.val[Sig.ODO];
        s.val[Sig.TRIP] = tripMi; s.ok[Sig.TRIP] = true; s.via[Sig.TRIP] = "∫ speed dt";
    }

    private static void stats(Sample s, long now) {
        pollCounter++;
        for (int c = 0; c < Sig.COUNT; c++) {
            double r = Double.isNaN(s.raw[c]) ? s.val[c] : s.raw[c];
            if (s.ok[c] && r != prevRaw[c]) { changeCounter[c]++; lastChange[c] = now; }
            prevRaw[c] = r;
        }
        if (now - secStart >= 1000) {
            pollsLastSec = pollCounter; pollCounter = 0;
            for (int c = 0; c < Sig.COUNT; c++) { changesLastSec[c] = changeCounter[c]; changeCounter[c] = 0; }
            secStart = now;
        }
    }

    public static double avgMovingMph() { return tripMovingSec > 1 ? tripMi / (tripMovingSec / 3600.0) : 0; }
}
