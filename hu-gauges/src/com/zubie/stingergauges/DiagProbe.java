package com.zubie.stingergauges;

import android.content.Context;
import android.content.pm.ComponentInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.IBinder;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.Enumeration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

import dalvik.system.DexFile;

/**
 * Read-only diagnostics probe (v0.3).
 *
 * Purpose: find out, on the real head unit, whether any car service or system app exposes an API for reading or
 * clearing engine trouble codes. It ONLY looks:
 *  - lists the binder services in ServiceManager and asks each for its interface name (the standard
 *    INTERFACE_TRANSACTION, answered by the Binder framework itself, never by a service method);
 *  - reflects over the AIDL interface classes it can load (method names, argument types, transaction codes);
 *  - lists classes in /system/framework and /system/app whose names look diagnostic (DexFile entries, no code run);
 *  - lists installed app components whose names look diagnostic.
 * It never invokes a service method, never sends a CAN or diagnostic frame, and never starts another app.
 */
final class DiagProbe {
    private DiagProbe() { }

    static final Pattern SVC = Pattern.compile("(?i)diag|dtc|obd|uds|fault|trouble|hscan|tm_|telemat|tmu|ccs|bluelink|uvo|gateway|cgw|micom|vehicle|engineer");
    static final Pattern WORD = Pattern.compile("(?i)diag|dtc|fault|trouble|obd|uds|freezeframe|clearcode|erase|mil(stat|lamp|_)");
    static final Pattern ACTION = Pattern.compile("(?i)^(set|request|req|reset|send|write|clear|erase|start|stop|do|exec|run|delete)");

    static volatile boolean running;
    static volatile String report = "";
    static volatile String summary = "Not run yet. Press Run probe (read-only).";
    static volatile long ranAt;

    static final class Found {
        int services, hkmc, svcFlagged, ifaces, readMethods, actionMethods, classes, comps;
        final List<String> candidates = new ArrayList<String>();
    }

    static void runAsync(final Context ctx, final Runnable done) {
        if (running) return;
        running = true;
        summary = "Probing… (read-only, takes a few seconds)";
        new Thread(new Runnable() {
            public void run() {
                try { report = DiagProbe.run(ctx); }
                catch (Throwable t) { report = "Probe failed: " + t; summary = report; }
                ranAt = System.currentTimeMillis();
                running = false;
                if (done != null) done.run();
            }
        }, "diag-probe").start();
    }

    static String run(Context ctx) {
        StringBuilder sb = new StringBuilder();
        Found f = new Found();
        sb.append("HU Gauges diagnostics probe (read-only)  ")
          .append(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date())).append('\n');
        sb.append("Build: ").append(Build.DISPLAY).append(" / ").append(Build.MODEL).append(" / SDK ").append(Build.VERSION.SDK_INT).append('\n');
        sb.append("Nothing here calls a service method or sends anything to the car.\n\n");

        // 1. binder services
        sb.append("== 1. Binder services ==\n");
        Set<String> descs = new LinkedHashSet<String>();
        String[] names = listServices();
        f.services = names.length;
        for (String n : names) {
            String d = descriptor(n);
            boolean hk = (d != null && d.startsWith("com.hkmc")) || n.contains("hkmc");
            if (hk) f.hkmc++;
            boolean flag = SVC.matcher(n).find() || (d != null && SVC.matcher(d).find());
            if (flag) f.svcFlagged++;
            if (hk || flag) {
                sb.append(flag ? " * " : "   ").append(n).append("  [").append(d == null ? "?" : d).append("]\n");
                if (d != null && d.length() > 0) descs.add(d);
            }
        }
        sb.append(String.format(Locale.US, "%d services, %d HKMC, %d matching diag/telematics/vehicle words\n\n", f.services, f.hkmc, f.svcFlagged));

        // 2. interface methods
        sb.append(managerMethods());
        sb.append("== 2. Interface methods (names only, never called) ==\n");
        ClassLoader cl = DiagProbe.class.getClassLoader();
        List<String> jars = systemJars();
        for (String d : descs) {
          try {
            Class<?> c = load(d, cl, jars, ctx);
            if (c == null) { sb.append("   ").append(d).append(": interface class not loadable\n"); continue; }
            f.ifaces++;
            int total = 0;
            StringBuilder hits = new StringBuilder();
            Method[] ms;
            try { ms = c.getDeclaredMethods(); }
            catch (Throwable t) {
                // a method signature names a class this app can't load (v0.4 crashed here): fall back to the Stub's TRANSACTION_ names
                List<String> tn = txnNames(c);
                sb.append("   ").append(d).append(": ").append(tn.size()).append(" methods (names from Stub; signatures need ")
                  .append(t.getClass().getSimpleName()).append(": ").append(t.getMessage()).append(")\n");
                for (String n : tn) {
                    if (!WORD.matcher(n).find()) continue;
                    boolean act = ACTION.matcher(n).find();
                    if (act) f.actionMethods++; else f.readMethods++;
                    String line = (act ? "ACTION " : "read?  ") + d + "." + n + "(…)" + txn(c, n, cl, jars, ctx);
                    sb.append("     ").append(line).append('\n');
                    f.candidates.add(line);
                }
                continue;
            }
            for (Method m : ms) {
                total++;
                if (!WORD.matcher(m.getName()).find()) continue;
                boolean act; String line;
                try {
                    act = ACTION.matcher(m.getName()).find() || m.getReturnType() == Void.TYPE;
                    line = (act ? "ACTION " : "read   ") + d + "." + sig(m) + txn(c, m.getName(), cl, jars, ctx);
                } catch (Throwable t) {
                    act = ACTION.matcher(m.getName()).find();
                    line = (act ? "ACTION " : "read?  ") + d + "." + m.getName() + "(…)" + txn(c, m.getName(), cl, jars, ctx);
                }
                if (act) f.actionMethods++; else f.readMethods++;
                hits.append("     ").append(line).append('\n');
                f.candidates.add(line);
            }
            sb.append("   ").append(d).append(": ").append(total).append(" methods\n").append(hits);
          } catch (Throwable t) { sb.append("   ").append(d).append(": skipped (").append(t).append(")\n"); }
        }
        sb.append('\n');

        // 3. classes with diagnostic names
        sb.append("== 3. System classes with diagnostic-looking names ==\n");
        for (String j : jars) {
            List<String> hit = new ArrayList<String>();
            try {
                DexFile df = dex(j);
                if (df == null) continue;
                for (Enumeration<String> e = df.entries(); e.hasMoreElements();) {
                    String cn = e.nextElement();
                    if (!cn.startsWith("com.hkmc") && !cn.startsWith("com.mobis") && !cn.startsWith("com.hyundai") && !cn.startsWith("com.kia")) continue;
                    String simple = cn.substring(cn.lastIndexOf('.') + 1);
                    if (WORD.matcher(simple).find()) hit.add(cn);
                }
            } catch (Throwable t) {
                continue;
            }
            if (hit.isEmpty()) continue;
            f.classes += hit.size();
            sb.append("   ").append(j).append('\n');
            for (int i = 0; i < hit.size() && i < 40; i++) sb.append("     ").append(hit.get(i)).append('\n');
            if (hit.size() > 40) sb.append("     … ").append(hit.size() - 40).append(" more\n");
        }
        sb.append('\n');

        // 4. app components
        sb.append("== 4. App components with diagnostic-looking names ==\n");
        try {
            PackageManager pm = ctx.getPackageManager();
            List<PackageInfo> pkgs = pm.getInstalledPackages(PackageManager.GET_ACTIVITIES | PackageManager.GET_SERVICES
                    | PackageManager.GET_RECEIVERS | PackageManager.GET_PROVIDERS);
            for (PackageInfo p : pkgs) {
                List<ComponentInfo> all = new ArrayList<ComponentInfo>();
                if (p.activities != null) all.addAll(Arrays.asList(p.activities));
                if (p.services != null) all.addAll(Arrays.asList(p.services));
                if (p.receivers != null) all.addAll(Arrays.asList(p.receivers));
                if (p.providers != null) all.addAll(Arrays.asList(p.providers));
                for (ComponentInfo ci : all) {
                    String n = ci.name == null ? "" : ci.name;
                    if (!WORD.matcher(n.substring(n.lastIndexOf('.') + 1)).find() && !WORD.matcher(p.packageName).find()) continue;
                    f.comps++;
                    sb.append("   ").append(p.packageName).append(" / ").append(n).append(ci.exported ? "  (exported)" : "").append('\n');
                }
            }
        } catch (Throwable t) { sb.append("   package list failed: ").append(t).append('\n'); }
        sb.append('\n');
        for (DexFile d : DEX.values()) { try { if (d != null) d.close(); } catch (Throwable ignored) { } }
        DEX.clear();

        try { sb.append('\n').append(SystemModeProbe.run(ctx)); }
        catch (Throwable t) { sb.append("\n== 5. Drive-mode probe failed: ").append(t).append("\n"); }

        String verdict;
        if (f.hkmc == 0) verdict = "No HKMC car services found: this is not running on a Gen5W head unit.";
        else if (f.candidates.isEmpty()) verdict = "No method with a trouble-code name was found on the car services. Auto-clear from the head unit is not possible with what this probe can see.";
        else verdict = f.readMethods + " read-style and " + f.actionMethods + " action-style diagnostic methods found. Section 5 calls 0-arg getters only and never calls setters.";
        summary = String.format(Locale.US, "%d services (%d HKMC, %d flagged) · %d interfaces read · %d diag methods · %d classes · %d app components\n%s",
                f.services, f.hkmc, f.svcFlagged, f.ifaces, f.readMethods + f.actionMethods, f.classes, f.comps, verdict);
        sb.insert(0, "SUMMARY: " + summary + "\n\n");
        return sb.toString();
    }

    static String save() throws Exception {
        String name = "diag-probe_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date(ranAt == 0 ? System.currentTimeMillis() : ranAt)) + ".txt";
        return Usb.write(name, report).getPath();
    }

    // ---- helpers (all read-only) ----

    private static final java.util.Map<String, DexFile> DEX = new java.util.HashMap<String, DexFile>();

    /** Opens an already-optimised jar/apk (odex beside it, or in dalvik-cache). Never runs dexopt. */
    static DexFile dex(String path) {
        if (DEX.containsKey(path)) return DEX.get(path);
        DexFile df = null;
        try {
            String odex = path.substring(0, path.lastIndexOf('.')) + ".odex";
            String cache = "/data/dalvik-cache/" + path.substring(1).replace('/', '@') + "@classes.dex";
            if (new File(odex).exists() || new File(cache).exists()) df = new DexFile(path);
        } catch (Throwable ignored) { df = null; }
        DEX.put(path, df);
        return df;
    }

    static String[] listServices() {
        try {
            Class<?> sm = Class.forName("android.os.ServiceManager");
            String[] r = (String[]) sm.getMethod("listServices").invoke(null);
            return r == null ? new String[0] : r;
        } catch (Throwable t) { return new String[0]; }
    }

    /** Interface name via IBinder.getInterfaceDescriptor() (framework INTERFACE_TRANSACTION, not a service method). */
    static String descriptor(String name) {
        try {
            Class<?> sm = Class.forName("android.os.ServiceManager");
            IBinder b = (IBinder) sm.getMethod("checkService", String.class).invoke(null, name);
            return b == null ? null : b.getInterfaceDescriptor();
        } catch (Throwable t) { return null; }
    }

    static List<String> systemJars() {
        List<String> out = new ArrayList<String>();
        String[] dirs = { "/system/framework", "/system/app", "/system/priv-app" };
        for (String d : dirs) {
            File[] fs = new File(d).listFiles();
            if (fs == null) continue;
            Arrays.sort(fs);
            for (File x : fs) {
                String n = x.getName().toLowerCase(Locale.US);
                if (!(n.endsWith(".jar") || n.endsWith(".apk"))) continue;
                if (d.equals("/system/framework") || SVC.matcher(n).find() || n.contains("hkmc") || n.contains("daudio") || n.contains("setting") || n.contains("system"))
                    out.add(x.getPath());
            }
        }
        return out;
    }

    /** Loads a class without initialising it: boot class path first, then system jars. */
    static Class<?> load(String name, ClassLoader cl, List<String> jars, Context ctx) {
        try { return Class.forName(name, false, cl); } catch (Throwable ignored) { }
        for (String j : jars) {
            try {
                DexFile df = dex(j);
                if (df == null) continue;
                Class<?> c = null;
                for (Enumeration<String> e = df.entries(); e.hasMoreElements();) {
                    if (name.equals(e.nextElement())) { c = df.loadClass(name, cl); break; }
                }
                if (c != null) return c;
            } catch (Throwable ignored) { }
        }
        return null;
    }

    /** AIDL transaction code, read from the Stub's TRANSACTION_ constant. */
    static String txn(Class<?> iface, String method, ClassLoader cl, List<String> jars, Context ctx) {
        try {
            Class<?> stub = Class.forName(iface.getName() + "$Stub", false, iface.getClassLoader());
            Field fl = stub.getDeclaredField("TRANSACTION_" + method);
            if (Modifier.isStatic(fl.getModifiers())) { fl.setAccessible(true); return String.format(Locale.US, "  txn 0x%x", fl.getInt(null)); }
        } catch (Throwable ignored) { }
        return "";
    }

    /** Method names from the AIDL Stub's TRANSACTION_ constants (field names only). */
    static List<String> txnNames(Class<?> iface) {
        List<String> out = new ArrayList<String>();
        try {
            Class<?> stub = Class.forName(iface.getName() + "$Stub", false, iface.getClassLoader());
            for (Field fl : stub.getDeclaredFields()) if (fl.getName().startsWith("TRANSACTION_")) out.add(fl.getName().substring(12));
        } catch (Throwable ignored) { }
        return out;
    }

    /** Every method name on the car-service objects the gauges already use (reflection only, nothing called). */
    static String managerMethods() {
        StringBuilder sb = new StringBuilder("== 2b. Methods on the managers the gauges use (names only) ==\n");
        Object[][] ms = VehicleSource.managers();
        if (ms == null) return sb.append("   not running against the car (demo mode or no services)\n\n").toString();
        Pattern want = Pattern.compile("(?i)temp|amb|out|drive|mode|dtc|diag|fault|rpm|engine|boost|oil|cool|fuel|torque|tps|throttle|maf|load");
        for (Object[] m : ms) {
            if (m[1] == null) { sb.append("   ").append(m[0]).append(": not bound\n"); continue; }
            List<String> names = new ArrayList<String>();
            try { for (Method x : m[1].getClass().getMethods()) if (x.getDeclaringClass() != Object.class) names.add(x.getName() + "/" + x.getParameterTypes().length); }
            catch (Throwable t) { names.addAll(txnNames(m[1].getClass().getInterfaces().length > 0 ? m[1].getClass().getInterfaces()[0] : m[1].getClass())); }
            java.util.Collections.sort(names);
            sb.append("   ").append(m[0]).append(" (").append(m[1].getClass().getName()).append("): ").append(names.size()).append(" methods\n");
            StringBuilder hit = new StringBuilder(), all = new StringBuilder();
            for (String n : names) { (want.matcher(n).find() ? hit : all).append(n).append("  "); }
            if (hit.length() > 0) sb.append("     interesting: ").append(hit).append('\n');
            sb.append("     others: ").append(all).append('\n');
        }
        return sb.append('\n').toString();
    }

    static String sig(Method m) {
        StringBuilder s = new StringBuilder(m.getName()).append('(');
        Class<?>[] p = m.getParameterTypes();
        for (int i = 0; i < p.length; i++) { if (i > 0) s.append(", "); s.append(p[i].getSimpleName()); }
        return s.append(") -> ").append(m.getReturnType().getSimpleName()).toString();
    }
}
