package com.zubie.stingergauges;

import android.content.Context;
import android.os.IBinder;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * Reads the vehicle signals the Gen5W head unit already exposes to apps, through the
 * car's own Android services (telematics CAN service, system service, BCM, climate).
 * READ-ONLY: every call goes through {@link #call}, which refuses any method name that
 * is not on the getter allowlist. No CAN writes, no diagnostics, no OBD.
 *
 * Drive mode is NOT read with BCM getDriveMode(): that "getter" sends a MICOM command. It comes
 * from a passive listener instead, see {@link BcmDriveMode}. Outside temp on this firmware is a
 * climate-service push, see {@link DatcOutsideTemp}.
 *
 * Sources (community research, firmware 260507): HMG-API docs/hook-points.md and
 * mod-reference.md, NEMESIS engine_sound VehicleProbe.java, gen5w-BatteryWatchdog TECHNICAL.md.
 */
public final class VehicleSource implements Source {
    /** The only methods this class will ever invoke on car services. */
    static final Set<String> ALLOWED = new HashSet<String>(Arrays.asList(
            "getCarSpeed", "IsCarMoving", "navi_getSasAngleVal", "getSasAngleVal", "getAccelPdlVal",
            "getCylPrsrVal", "getBatSoc", "getOdometer", "getGearPosition",
            "getGearPStatus", "getEPBStatus", "getParkingBrakeStatus",
            "getSpeed_KMHUnit", "getVehicleSpeed",
            "getAmbientTempF", "getAmbientTempC", "getAmbientTempStateF", "getAmbientTempStateC",
            "getDatcStatus", "getPowerStatus",
            // v0.6, found by the in-car probe (hscan and system service getters with no arguments, value-returning)
            "getTemperatureF", "getTemperatureC", "getTeperatureUnit", "getTempDisplyStatus",
            "getLongAccelVal", "getSasSpdVal", "getVehicleMovement", "getEngineRunningTime", "getCarInfoEnginRunTime",
            "getFuelLevel", "getFuelDispLvl", "getIndividualDriveMode", "getAdditionalDriveModeStatus", "getTerrainMode",
            // v0.12: 12V SoC fallbacks and battery-sensor flags (read-only getters)
            "getBatSoc_M", "getBatSocSegment", "getSocStatus",
            "getBATSNSRError", "getBATSNSRInvalid", "getBATSNSRState",
            "asInterface", "getService", "getInstance"));
    /** Belt and braces: never, even if someone edits the allowlist. */
    static final String[] FORBIDDEN_PREFIX = { "set", "request", "req", "reset", "send", "write", "clear" };

    private final Context app;
    private Object hscan, system, bcm, bcmSvc, vim, datc, power;
    private long lastLookup;
    private final StringBuilder status = new StringBuilder();

    public VehicleSource(Context c) { app = c.getApplicationContext(); }

    private static volatile VehicleSource last;
    /** For the read-only probe: the manager objects in use, by name. */
    static Object[][] managers() {
        VehicleSource v = last;
        if (v == null) return null;
        return new Object[][] { { "hscan", v.hscan }, { "system", v.system }, { "BCMManager", v.bcm }, { "IBCMService", v.bcmSvc }, { "VehicleInfoManager", v.vim }, { "DATC", v.datc }, { "power", v.power } };
    }

    @Override public String name() { return "Head unit (car services)"; }

    @Override public String services() { return status.toString(); }

    private void lookup() {
        long now = System.currentTimeMillis();
        if (now - lastLookup < 10000 && (hscan != null || bcm != null)) return;
        if (now - lastLookup < 3000) return;
        lastLookup = now;
        status.setLength(0);
        last = this;
        if (hscan == null) hscan = stub("tm_hscan_service", "com.hkmc.telematics.hscan.tm_interface.ITM_HSCANService$Stub");
        if (system == null) system = stub("com.hkmc.micom.system", "com.hkmc.micom.ISystemService$Stub");
        if (bcm == null) bcm = construct("com.hkmc.bcm.BCMManager");
        if (bcmSvc == null) bcmSvc = stub("com.hkmc.micom.bcm", "com.hkmc.bcm.IBCMService$Stub");
        if (vim == null) vim = singleton("com.hkmc.VehicleInfoManager");
        if (datc == null) datc = datcFromVim();
        if (datc == null) datc = construct("com.hkmc.datc.DATCManager");
        if (datc == null) datc = stub("com.hkmc.micom.datc", "com.hkmc.datc.IDATCService$Stub");
        if (power == null) power = construct("com.hkmc.power.MicomPowerManager");
        if (CarPower.asleep) DatcOutsideTemp.pause();
        else DatcOutsideTemp.resume();
        status.append("tm_hscan_service: ").append(hscan != null ? "bound" : "missing").append('\n')
              .append("system service: ").append(system != null ? "bound" : "missing").append('\n')
              .append("BCMManager: ").append(bcm != null ? "ok" : "missing").append('\n')
              .append("IBCMService: ").append(bcmSvc != null ? "bound" : "missing").append('\n')
              .append("VehicleInfoManager: ").append(vim != null ? "ok" : "missing").append('\n')
              .append("climate (DATC): ").append(datc != null ? "ok" : "missing").append('\n')
              .append("power: ").append(power != null ? "ok" : "missing").append('\n')
              .append("drive mode: ").append(BcmDriveMode.status).append('\n')
              .append("outside temp: ").append(DatcOutsideTemp.status).append('\n')
              .append("GPS: ").append(GpsSpeed.status);
    }

    private Object stub(String service, String stubClass) {
        try {
            Class<?> sm = Class.forName("android.os.ServiceManager");
            IBinder b = (IBinder) sm.getMethod("getService", String.class).invoke(null, service);
            if (b == null) return null;
            return Class.forName(stubClass).getMethod("asInterface", IBinder.class).invoke(null, b);
        } catch (Throwable t) { return null; }
    }

    private Object construct(String cls) {
        try { return Class.forName(cls).getConstructor(Context.class).newInstance(app); } catch (Throwable t) { return null; }
    }

    private Object singleton(String cls) {
        try { return Class.forName(cls).getMethod("getInstance", Context.class).invoke(null, app); } catch (Throwable t) { return null; }
    }

    /** DATCManager from VehicleInfoManager.getService; the Context constructor can leave the service unbound. */
    private Object datcFromVim() {
        if (vim == null) return null;
        try {
            String name = "datc";
            try {
                Object f = Class.forName("com.hkmc.VehicleInfoManager").getField("DATC_SERVICE").get(null);
                if (f instanceof String && ((String) f).length() > 0) name = (String) f;
            } catch (Throwable ignored) { }
            return call(vim, "getService", name);
        } catch (Throwable t) { return null; }
    }

    /** Why the latest {@link #call} returned null (service missing, no such getter, or what the service threw). */
    static volatile String lastFail = "";

    static String why(Throwable t) {
        if (t instanceof java.lang.reflect.InvocationTargetException && t.getCause() != null) t = t.getCause();
        String m = t.getMessage();
        if (m != null && m.length() > 60) m = m.substring(0, 60) + "…";
        return t.getClass().getSimpleName() + (m == null || m.isEmpty() ? "" : ": " + m);
    }

    /** The single gate for every car-service call. */
    static Object call(Object target, String name, Object... args) {
        if (target == null) { lastFail = "service missing"; return null; }
        if (!ALLOWED.contains(name)) throw new SecurityException("not an allowed getter: " + name);
        String lower = name.toLowerCase();
        for (String p : FORBIDDEN_PREFIX) if (lower.startsWith(p)) throw new SecurityException("forbidden: " + name);
        try {
            for (Method m : target.getClass().getMethods()) {
                if (!m.getName().equals(name) || m.getParameterTypes().length != args.length) continue;
                // v0.6: a "getter" that returns nothing is really a request to the car (BCM getDriveMode is one): never call it
                if (m.getReturnType() == Void.TYPE && !name.equals("asInterface")) throw new SecurityException("void getter refused: " + name);
                Object[] a = args.clone();
                Class<?>[] pt = m.getParameterTypes();
                for (int i = 0; i < a.length; i++) {
                    if (pt[i] == byte.class && a[i] instanceof Number) a[i] = ((Number) a[i]).byteValue();
                    else if (pt[i] == int.class && a[i] instanceof Number) a[i] = ((Number) a[i]).intValue();
                }
                Object r = m.invoke(target, a);
                lastFail = r == null ? "returned null" : "";
                return r;
            }
            lastFail = "no such getter on this firmware";
        } catch (Throwable t) { lastFail = (t instanceof SecurityException ? "" : "threw ") + why(t); }
        return null;
    }

    static Double num(Object o) {
        if (o instanceof Number) return ((Number) o).doubleValue();
        if (o instanceof Boolean) return ((Boolean) o) ? 1.0 : 0.0;
        return null;
    }

    private static void put(Sample s, int ch, Object raw, String via, double scaled) {
        s.raw[ch] = num(raw) == null ? Double.NaN : num(raw);
        s.val[ch] = scaled;
        s.ok[ch] = true;
        s.via[ch] = via;
    }

    /** v0.11: leave the channel as NO DATA but say why in Self-test (Source column) and show the raw value it rejected. */
    private static void miss(Sample s, int ch, Object raw, String via, String reason) {
        Double v = num(raw);
        s.raw[ch] = v == null ? Double.NaN : v;
        s.ok[ch] = false;
        s.via[ch] = via + " - " + reason;
    }

    @Override public void poll(Sample s, Calib cal) {
        lookup();
        pollExtras();
        // Speed: hscan getCarSpeed(0) km/h -> BCM getSpeed_KMHUnit (2 counts per km/h) -> VehicleInfoManager
        Object r = call(hscan, "getCarSpeed", 0);
        Double v = num(r);
        if (v != null && v >= 0 && v < 400) put(s, Sig.SPEED, r, "hscan.getCarSpeed(0)", v * Sig.KMH_TO_MPH);
        else {
            r = call(bcm, "getSpeed_KMHUnit"); v = num(r);
            if (v != null && v >= 0 && v < 800) put(s, Sig.SPEED, r, "BCM.getSpeed_KMHUnit/2", v * 0.5 * Sig.KMH_TO_MPH);
            else {
                r = call(vim, "getVehicleSpeed"); v = num(r);
                if (v != null && v >= 0 && v < 400) put(s, Sig.SPEED, r, "VehicleInfo.getVehicleSpeed", v * Sig.KMH_TO_MPH);
            }
        }
        r = call(hscan, "getAccelPdlVal"); v = num(r);
        if (v != null && v >= 0) put(s, Sig.PEDAL, r, "hscan.getAccelPdlVal", cal.pedalPct(v));
        r = call(hscan, "getCylPrsrVal"); v = num(r);
        if (v != null) put(s, Sig.BRAKE, r, "hscan.getCylPrsrVal", cal.brakePct(v));
        r = call(hscan, "navi_getSasAngleVal"); v = num(r);
        if (v != null) {
            double raw = v;
            if (raw > 32767) raw -= 65536; // signed 16-bit, 0.1 deg
            put(s, Sig.STEER, r, "hscan.navi_getSasAngleVal x0.1", raw * 0.1);
        } else {
            r = call(hscan, "getSasAngleVal"); v = num(r);
            if (v != null) put(s, Sig.STEER, r, "hscan.getSasAngleVal", v);
        }
        pollBat12(s);
        r = call(hscan, "getOdometer", 0); v = num(r);
        if (v != null && v > 0) put(s, Sig.ODO, r, "hscan.getOdometer(0)", v * Sig.KMH_TO_MPH);
        // Gear: hscan raw nibble, P from the system service
        Object gp = call(system, "getGearPStatus");
        r = call(hscan, "getGearPosition"); v = num(r);
        Double p = num(gp);
        if (v != null) put(s, Sig.GEAR, r, "hscan.getGearPosition", Sig.gearCode(v.intValue(), p));
        else if (p != null) put(s, Sig.GEAR, gp, "system.getGearPStatus", p == 1 ? Sig.GEAR_P : Sig.GEAR_UNKNOWN);
        r = call(system, "getEPBStatus"); v = num(r);
        if (v != null) put(s, Sig.PBRAKE, r, "system.getEPBStatus", v.intValue() == epbOnRaw() ? 1 : 0);
        else { r = call(system, "getParkingBrakeStatus"); v = num(r); if (v != null) put(s, Sig.PBRAKE, r, "system.getParkingBrakeStatus", v != 0 ? 1 : 0); }
        int dm = BcmDriveMode.poll();
        if (dm >= 0) put(s, Sig.DMODE, dm, "BCM listener onDriveModeChanged", dm);
        double g = GpsSpeed.fresh();
        if (!Double.isNaN(g)) put(s, Sig.GPS, g, "Android GPS (head unit nav)", g);
        pollOutTemp(s);
    }

    /**
     * 12V charge is a state-of-charge percentage, not a voltage. hscan.getBatSoc is the battery
     * sensor; on this Stinger it stayed invalid (-1 / dumpsys 255) after the car sat 4+ hours.
     * Body control also publishes a level: getBatSoc_M, then getSocStatus (the same order the
     * telematics stack uses). Extra readings keep the sensor flags so Self-test can show whether
     * the gateway is sending anything at all.
     */
    private void pollBat12(Sample s) {
        Object r = call(hscan, "getBatSoc");
        Double v = num(r);
        if (socOk(v)) { put(s, Sig.BAT12, r, "hscan.getBatSoc", v); return; }
        String hscanWhy = v != null ? "invalid " + v.longValue() : lastFail;
        Object bcmT = bcm != null ? bcm : bcmSvc;
        r = call(bcmT, "getBatSoc_M");
        Double m = num(r);
        if (socOk(m)) { put(s, Sig.BAT12, r, "BCM.getBatSoc_M", m); return; }
        if (bcmT == bcm && bcmSvc != null) {
            r = call(bcmSvc, "getBatSoc_M");
            m = num(r);
            if (socOk(m)) { put(s, Sig.BAT12, r, "IBCMService.getBatSoc_M", m); return; }
        }
        String mWhy = m != null ? String.valueOf(m.longValue()) : lastFail;
        r = call(bcmT, "getSocStatus");
        Double st = num(r);
        if (socOk(st)) { put(s, Sig.BAT12, r, "BCM.getSocStatus", st); return; }
        if (bcmT == bcm && bcmSvc != null) {
            r = call(bcmSvc, "getSocStatus");
            st = num(r);
            if (socOk(st)) { put(s, Sig.BAT12, r, "IBCMService.getSocStatus", st); return; }
        }
        String stWhy = st != null ? String.valueOf(st.longValue()) : lastFail;
        r = call(bcmT, "getBatSocSegment");
        Double seg = num(r);
        if (socOk(seg)) { put(s, Sig.BAT12, r, "BCM.getBatSocSegment", seg); return; }
        if (bcmT == bcm && bcmSvc != null) {
            r = call(bcmSvc, "getBatSocSegment");
            seg = num(r);
            if (socOk(seg)) { put(s, Sig.BAT12, r, "IBCMService.getBatSocSegment", seg); return; }
        }
        miss(s, Sig.BAT12, v != null ? v : m, "hscan.getBatSoc",
                hscanWhy + "; BCM.getBatSoc_M=" + mWhy + "; BCM.getSocStatus=" + stWhy);
    }

    static boolean socOk(Double v) { return v != null && v >= 0 && v <= 100; }

    /**
     * Outside temp: listener push first (this firmware has no DATC getter), then the older
     * getter / hscan fallbacks. If none answers, Self-test names the listener and why it failed.
     */
    private void pollOutTemp(Sample s) {
        float live = DatcOutsideTemp.fahrenheit();
        if (DatcOutsideTemp.ok()) {
            put(s, Sig.OUTTEMP, DatcOutsideTemp.raw, DatcOutsideTemp.via, live);
            return;
        }
        Object r = call(datc, "getAmbientTempF");
        Double v = num(r);
        String tFail = "DATC listener: " + DatcOutsideTemp.status
                + "; DATC.getAmbientTempF: " + (v != null ? "out of range " + v : lastFail);
        if (v != null && DatcOutsideTemp.validF(v, null)) { put(s, Sig.OUTTEMP, r, "DATC.getAmbientTempF", v); return; }
        r = call(datc, "getAmbientTempC"); v = num(r);
        if (v != null && DatcOutsideTemp.validC(v, null)) { put(s, Sig.OUTTEMP, r, "DATC.getAmbientTempC x1.8+32", v * 1.8 + 32); return; }
        if ((v = num(r = call(hscan, "getTemperatureF"))) != null && v > -40 && v < 140 && v != 0) { put(s, Sig.OUTTEMP, r, "hscan.getTemperatureF", v); return; }
        if ((v = num(r = call(hscan, "getTemperatureC"))) != null && v > -40 && v < 60 && v != 0) { put(s, Sig.OUTTEMP, r, "hscan.getTemperatureC x1.8+32", v * 1.8 + 32); return; }
        Object st = call(datc, "getDatcStatus");
        r = call(st, "getAmbientTempF"); v = num(r);
        Integer state = null;
        Object sr = call(st, "getAmbientTempStateF");
        if (sr instanceof Number) state = ((Number) sr).intValue();
        if (v != null && DatcOutsideTemp.validF(v, state)) { put(s, Sig.OUTTEMP, r, "DatcStatus.getAmbientTempF", v); return; }
        miss(s, Sig.OUTTEMP, DatcOutsideTemp.raw, "no source", tFail);
    }

    /** Raw value of system.getEPBStatus that means "applied" (learned in Settings > Calibration; v0.4 assumed 2). */
    static int epbOnRaw() { return Hub.prefs.getInt("epbOnRaw", 2); }

    // ---- v0.6 extra readings: candidates found by the probe, shown raw in Self-test so their meaning can be mapped ----
    static final String[][] EXTRAS = {
            { "hscan", "getBatSoc", "12V charge (battery sensor)" },
            { "bcm", "getBatSoc_M", "12V charge (BCM getBatSoc_M)" },
            { "bcm", "getSocStatus", "12V charge (BCM getSocStatus)" },
            { "bcm", "getBatSocSegment", "12V charge (BCM segment)" },
            { "hscan", "getBATSNSRState", "12V sensor state" },
            { "hscan", "getBATSNSRInvalid", "12V sensor invalid flag" },
            { "hscan", "getBATSNSRError", "12V sensor error flag" },
            { "hscan", "getTemperatureF", "Temperature F (outside?)" },
            { "hscan", "getTemperatureC", "Temperature C (outside?)" },
            { "hscan", "getTeperatureUnit", "Temperature unit" },
            { "hscan", "getLongAccelVal", "Long. accel sensor (raw)" },
            { "hscan", "getSasSpdVal", "Steering speed (raw)" },
            { "hscan", "getVehicleMovement", "Vehicle moving" },
            { "hscan", "getEngineRunningTime", "Engine running time" },
            { "hscan", "getCarInfoEnginRunTime", "Engine run time (trip)" },
            { "hscan", "getFuelLevel", "Fuel level" },
            { "hscan", "getFuelDispLvl", "Fuel display level" },
            { "system", "getEPBStatus", "EPB status (raw)" },
            { "system", "getParkingBrakeStatus", "Parking brake status (raw)" },
            { "system", "getIndividualDriveMode", "Drive mode? (individual)" },
            { "system", "getAdditionalDriveModeStatus", "Drive mode? (additional)" },
            { "system", "getTerrainMode", "Terrain mode" },
    };
    static final String[] extraNow = new String[EXTRAS.length];
    static final String[] extraFirst = new String[EXTRAS.length];
    static final int[] extraChanges = new int[EXTRAS.length];
    private long lastExtras;

    private void pollExtras() {
        long now = System.currentTimeMillis();
        if (now - lastExtras < 500) return;
        lastExtras = now;
        for (int i = 0; i < EXTRAS.length; i++) {
            Object t = extraTarget(EXTRAS[i][0]);
            String val;
            try {
                Object r = call(t, EXTRAS[i][1]);
                if (r == null && "bcm".equals(EXTRAS[i][0]) && bcmSvc != null && t != bcmSvc) {
                    r = call(bcmSvc, EXTRAS[i][1]);
                    t = bcmSvc;
                }
                val = r == null ? (t == null ? "service missing" : "no value (" + lastFail + ")") : String.valueOf(r);
            }
            catch (SecurityException e) { val = "refused: " + e.getMessage(); }
            catch (Throwable e) { val = "error " + e.getClass().getSimpleName(); }
            if (extraFirst[i] == null) extraFirst[i] = val;
            if (extraNow[i] != null && !extraNow[i].equals(val)) extraChanges[i]++;
            extraNow[i] = val;
        }
    }

    private Object extraTarget(String src) {
        if ("hscan".equals(src)) return hscan;
        if ("bcm".equals(src)) return bcm != null ? bcm : bcmSvc;
        return system;
    }

    static String extrasText() {
        StringBuilder b = new StringBuilder("== Extra readings (probe candidates, raw; first → now, changes) ==\n");
        for (int i = 0; i < EXTRAS.length; i++)
            b.append(String.format(java.util.Locale.US, "%-30s %-38s %s → %s  (%d)\n", EXTRAS[i][2], EXTRAS[i][0] + "." + EXTRAS[i][1],
                    extraFirst[i] == null ? "-" : extraFirst[i], extraNow[i] == null ? "-" : extraNow[i], extraChanges[i]));
        return b.toString();
    }

    @Override public void close() { DatcOutsideTemp.pause(); }
}
