package com.zubie.stingergauges;

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.IBinder;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Read-only probe of ISystemService / BCM / HSCAN getters related to drive mode,
 * N-mode, oil/coolant, lap timer, performance options, and launch control.
 *
 * 0-arg getters are invoked and their values logged. Setters and request* methods
 * are listed by name only and are NEVER called. IBCMService.getDriveMode() is not
 * called (it can pop the drive-mode OSD); drive mode is read from BcmDriveMode's listener.
 */
final class SystemModeProbe {
    private SystemModeProbe() { }
    static volatile String report = "";
    static volatile String individualRaw = "";
    static volatile String additionalRaw = "";
    static volatile String terrainRaw = "";
    static volatile String ecsRaw = "";
    static volatile String longAccelRaw = "";
    static volatile String trimRaw = "";
    static volatile boolean launchSetterFound;

    static final String[] GETTERS_SYSTEM = {
        "getIndividualDriveMode", "getAdditionalDriveModeStatus", "getTerrainMode",
        "isTerrainModeSupported", "getPerformaceTabType", "getVehicleTrimInfo",
        "getEcoCoastingStatus", "getFuelType", "getTcuType", "getTcuTypeStatus",
        "getClassStatus", "getCANDBGeneration"
    };
    static final String[] GETTERS_BCM = { "getEcsStatus", "getEngineStatus", "getEngineStatusValue", "getClutchStatus" };
    static final String[] GETTERS_HSCAN = { "getLongAccelVal", "getGearPosition", "getEngineOilStatus", "getEngineType" };
    static final String[] SETTERS_NAMED_NOT_CALLED = {
        "ISystemService.setIndividualDriveMode(2)",
        "ISystemService.setAdditionalDriveMode(1)",
        "ISystemService.setEcoCoastingMode(1)",
        "ISystemService.setPerformaceTabType(1)",
        "ISystemService.setFactoryMode(1)  [do not call]",
        "ISystemService.setTurboBoostUnit(1)",
        "ISystemService.requestPerformanceOption(1)",
        "ISystemService.requestDriveCustomMode2(1)",
        "ISystemService.requestNewMyDriveMode(1)",
        "ISystemService.requestNModeData(1)",
        "ISystemService.requestNModeZeroSpeed(1)",
        "ISystemService.requestOilCoolantTemperature(0)",
        "ISystemService.requestNewLapTimer(1)",
        "ISystemService.requestLapTimeSetting(1)",
        "ISystemService.requestNAddInfo(0)",
        "ISystemService.resetIndividualDriveModeInstance(0)",
        "IBCMService.getDriveMode()  [not called: can pop OSD]"
    };

    static String run(Context ctx) {
        StringBuilder sb = new StringBuilder();
        sb.append("== 5. Drive-mode / N / launch / oil-coolant probe (0-arg getters only) ==\n");
        sb.append("Setters and request* methods are listed, not invoked.\n");
        sb.append("BcmDriveMode listener: ").append(BcmDriveMode.status)
          .append("  last=").append(BcmDriveMode.mode)
          .append(" (").append(Sig.modeName(BcmDriveMode.mode)).append(")\n");

        launchSetterFound = false;
        List<String> launchHits = new ArrayList<String>();
        try {
            scanNames(sb, launchHits);
        } catch (Throwable t) {
            sb.append("  name scan failed: ").append(t).append('\n');
        }
        if (launchHits.isEmpty()) {
            sb.append("LAUNCH/LC/TCS/ESC-off: no method name matched launch, LC, startControl, traction, TCS, ESC off, or stability.\n");
            sb.append("Stinger stock launch control is a pedal procedure (Sport, TCS off, brake + throttle), not a HU arm button.\n");
            sb.append("No activate action is wired.\n");
        } else {
            sb.append("LAUNCH-RELATED NAMES (not called unless a 0-arg getter below):\n");
            for (String h : launchHits) sb.append("  ").append(h).append('\n');
        }

        sb.append("\nCandidate setters / request* (NOT called):\n");
        for (String n : SETTERS_NAMED_NOT_CALLED) sb.append("  ").append(n).append('\n');

        sb.append("\nISystemService 0-arg getters:\n");
        Object system = stub(ctx, "com.hkmc.micom.system", "com.hkmc.micom.ISystemService$Stub");
        for (String n : GETTERS_SYSTEM) {
            String v = callGet(system, n);
            remember(n, v);
            sb.append("  ").append(n).append(" = ").append(v).append('\n');
        }

        sb.append("\nBCMManager 0-arg getters (getDriveMode is skipped):\n");
        Object bcm = manager(ctx, "com.hkmc.bcm.BCMManager");
        for (String n : GETTERS_BCM) {
            String v = callGet(bcm, n);
            remember(n, v);
            sb.append("  ").append(n).append(" = ").append(v);
            if ("getEcsStatus".equals(n)) sb.append("  (name is ECS: likely Electronic Controlled Suspension, not ESC)");
            sb.append('\n');
        }

        sb.append("\nHSCAN 0-arg getters:\n");
        Object hscan = stub(ctx, "com.hkmc.telematics.hscan", "com.hkmc.telematics.hscan.tm_interface.ITM_HSCANService$Stub");
        if (hscan == null) hscan = stub(ctx, "com.hkmc.micom.hscan", "com.hkmc.telematics.hscan.tm_interface.ITM_HSCANService$Stub");
        for (String n : GETTERS_HSCAN) {
            String v = callGet(hscan, n);
            remember(n, v);
            sb.append("  ").append(n).append(" = ").append(v).append('\n');
        }

        sb.append("\nStock screens present:\n");
        sb.append("  com.android.vehiclesettings/.VehicleSetting: ")
          .append(present(ctx, "com.android.vehiclesettings", "com.android.vehiclesettings.VehicleSetting") ? "yes" : "no").append('\n');
        sb.append("  com.hkmc.app.nmode.ui/.NMode_MainActivity: ")
          .append(present(ctx, "com.hkmc.app.nmode.ui", "com.hkmc.app.nmode.ui.NMode_MainActivity") ? "yes" : "no").append('\n');

        report = sb.toString();
        return report;
    }

    private static void remember(String n, String v) {
        if ("getIndividualDriveMode".equals(n)) individualRaw = v;
        else if ("getAdditionalDriveModeStatus".equals(n)) additionalRaw = v;
        else if ("getTerrainMode".equals(n) || "isTerrainModeSupported".equals(n))
            terrainRaw = (terrainRaw.length() == 0 ? "" : terrainRaw + " | ") + n + "=" + v;
        else if ("getEcsStatus".equals(n)) ecsRaw = v;
        else if ("getLongAccelVal".equals(n)) longAccelRaw = v;
        else if ("getVehicleTrimInfo".equals(n)) trimRaw = v;
    }

    private static void scanNames(StringBuilder sb, List<String> launchHits) {
        String[] ifaces = {
            "com.hkmc.micom.ISystemService", "com.hkmc.bcm.IBCMService",
            "com.hkmc.mode.IModeManager", "com.hkmc.usm.IUSMService",
            "com.hkmc.telematics.hscan.tm_interface.ITM_HSCANService"
        };
        ClassLoader cl = SystemModeProbe.class.getClassLoader();
        for (String d : ifaces) {
            try {
                Class<?> c = Class.forName(d);
                Method[] ms = c.getDeclaredMethods();
                sb.append("  ").append(d).append(" methods: ").append(ms.length).append('\n');
                for (Method m : ms) {
                    String n = m.getName();
                    String low = n.toLowerCase(Locale.US);
                    if (low.contains("launch") || low.contains("startcontrol") || low.equals("lc")
                            || low.contains("traction") || low.contains("tcs")
                            || low.contains("escoff") || low.contains("tcsoff")
                            || (low.contains("stability") && (low.contains("set") || low.contains("get")))
                            || low.contains("grinshift")) {
                        launchHits.add(d + "." + n);
                        if (low.startsWith("set") || low.startsWith("request") || low.startsWith("req"))
                            launchSetterFound = true;
                    }
                }
            } catch (Throwable ignored) { }
        }
    }

    private static Object stub(Context ctx, String service, String stubClass) {
        try {
            Class<?> sm = Class.forName("android.os.ServiceManager");
            IBinder b = (IBinder) sm.getMethod("getService", String.class).invoke(null, service);
            if (b == null) return null;
            Class<?> stub = Class.forName(stubClass);
            return stub.getMethod("asInterface", IBinder.class).invoke(null, b);
        } catch (Throwable t) { return null; }
    }

    private static Object manager(Context ctx, String clsName) {
        try {
            Class<?> c = Class.forName(clsName);
            try {
                Method get = c.getMethod("getInstance", Context.class);
                return get.invoke(null, ctx.getApplicationContext());
            } catch (NoSuchMethodException e) {
                Method get = c.getMethod("getInstance");
                return get.invoke(null);
            }
        } catch (Throwable t) { return null; }
    }

    private static String callGet(Object target, String name) {
        if (target == null) return "(service not available)";
        try {
            Method m = target.getClass().getMethod(name);
            Object r = m.invoke(target);
            if (r == null) return "null";
            return String.valueOf(r);
        } catch (NoSuchMethodException e) {
            return "(method not present)";
        } catch (Throwable t) {
            Throwable c = t.getCause() != null ? t.getCause() : t;
            return "error: " + c.getClass().getSimpleName() + " " + String.valueOf(c.getMessage());
        }
    }

    static boolean present(Context ctx, String pkg, String cls) {
        try {
            ctx.getPackageManager().getActivityInfo(new android.content.ComponentName(pkg, cls), 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) { return false; }
        catch (Throwable t) { return false; }
    }
}
