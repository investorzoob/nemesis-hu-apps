package com.nathan.btscanner;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.Context;
import android.os.IBinder;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Privileged setPairingConfirmation fallbacks for API 19 / Telechips.
 * Tries IBluetooth / IBluetoothManager reflection in-process, then
 * {@code service call} and an {@code app_process} helper under su.
 * Also usable as {@code app_process ... com.nathan.btscanner.RootBt confirm <addr> [key]}.
 */
public final class RootBt {
    public static void main(String[] args) {
        try {
            if (args == null || args.length < 2 || !"confirm".equals(args[0])) {
                System.out.println("usage: RootBt confirm <address> [passkey]");
                System.exit(2);
                return;
            }
            String addr = args[1];
            Log log = new Log() {
                public void line(String s) { System.out.println(s); }
            };
            BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
            if (a == null) {
                log.line("RootBt main: no BluetoothAdapter");
                System.out.println("ROOTBT_FAIL");
                System.exit(1);
                return;
            }
            BluetoothDevice d = a.getRemoteDevice(addr);
            boolean ok = confirmInProcess(d, true, log);
            System.out.println(ok ? "ROOTBT_OK" : "ROOTBT_FAIL");
            System.exit(ok ? 0 : 1);
        } catch (Throwable t) {
            System.out.println("RootBt main failed: " + AdapterInfo.err(t));
            System.out.println("ROOTBT_FAIL");
            System.exit(1);
        }
    }

    interface Log { void line(String s); }

    /** In-process privileged attempts only (fast — must run on the pairing broadcast). */
    static boolean confirmInProcess(BluetoothDevice d, boolean confirm, Log log) {
        boolean ok = false;
        ok |= tryDeviceService(d, confirm, log);
        ok |= tryServiceManager("bluetooth", d, confirm, log);
        ok |= tryBluetoothManager(d, confirm, log);
        return ok;
    }

    /**
     * If in-process confirm failed, try su / service call / app_process.
     * Slower; may lose the race if the stack already dropped the bond.
     */
    static boolean confirmPrivileged(Context ctx, BluetoothDevice d, boolean confirm, int passkey, Log log) {
        boolean ok = confirmInProcess(d, confirm, log);
        if (ok) return true;
        return confirmViaShell(ctx, d, confirm, passkey, log);
    }

    static boolean confirmViaShell(Context ctx, BluetoothDevice d, boolean confirm, int passkey, Log log) {
        String addr = Devices.address(d);
        boolean ok = tryServiceCall(addr, confirm, log);
        if (ok) return true;
        return tryAppProcess(ctx, addr, passkey, log);
    }

    private static boolean tryDeviceService(BluetoothDevice d, boolean confirm, Log log) {
        try {
            Field f = BluetoothDevice.class.getDeclaredField("mService");
            f.setAccessible(true);
            Object svc = f.get(d);
            if (svc == null) {
                log.line("IBluetooth mService is null (proxy not attached)");
                return false;
            }
            log.line("IBluetooth mService class=" + svc.getClass().getName());
            return invokeConfirm(svc, d, confirm, "mService", log);
        } catch (Throwable t) {
            log.line("mService setPairingConfirmation failed: " + AdapterInfo.err(t));
            return false;
        }
    }

    private static boolean tryServiceManager(String name, BluetoothDevice d, boolean confirm, Log log) {
        try {
            IBinder raw = getService(name);
            if (raw == null) {
                log.line("ServiceManager.getService(\"" + name + "\") = null");
                return false;
            }
            log.line("ServiceManager.getService(\"" + name + "\")=" + raw.getClass().getName()
                    + "  ping=" + raw.pingBinder() + "  iface=" + safeInterface(raw));
            Object stub = asInterface("android.bluetooth.IBluetooth$Stub", raw);
            if (stub == null) {
                log.line("IBluetooth.Stub.asInterface(\"" + name + "\") = null");
                return false;
            }
            log.line("IBluetooth from \"" + name + "\" class=" + stub.getClass().getName());
            return invokeConfirm(stub, d, confirm, "IBluetooth/" + name, log);
        } catch (Throwable t) {
            log.line("ServiceManager \"" + name + "\" failed: " + AdapterInfo.err(t));
            return false;
        }
    }

    private static boolean tryBluetoothManager(BluetoothDevice d, boolean confirm, Log log) {
        try {
            IBinder raw = getService("bluetooth_manager");
            if (raw == null) {
                log.line("ServiceManager.getService(\"bluetooth_manager\") = null");
                return false;
            }
            Object mgr = asInterface("android.bluetooth.IBluetoothManager$Stub", raw);
            if (mgr == null) {
                log.line("IBluetoothManager.Stub.asInterface = null");
                return false;
            }
            log.line("IBluetoothManager class=" + mgr.getClass().getName());
            Object ibt = null;
            String how = "";
            Method[] ms = mgr.getClass().getMethods();
            for (int i = 0; i < ms.length; i++) {
                String n = ms[i].getName();
                if ("getBluetooth".equals(n) || "getAddress".equals(n)) continue;
                if ("registerAdapter".equals(n) && ms[i].getParameterTypes().length == 1) {
                    how = "registerAdapter";
                    // skip — needs a callback stub we may not have
                }
            }
            ibt = invokeNoArg(mgr, "getBluetoothAdapter");
            if (ibt == null) ibt = invokeNoArg(mgr, "getBluetooth");
            if (ibt == null) {
                // Some 4.4 builds expose getAdapterBinder or similar
                ibt = invokeNoArg(mgr, "getBluetoothGatt"); // not IBluetooth
                if (ibt != null) {
                    log.line("IBluetoothManager.getBluetoothGatt=" + ibt.getClass().getName() + " (not IBluetooth, skip)");
                    ibt = null;
                }
            }
            if (ibt == null) {
                log.line("IBluetoothManager has no getBluetooth(); methods=" + methodNames(mgr));
                return false;
            }
            log.line("IBluetooth via manager (" + how + ") class=" + ibt.getClass().getName());
            return invokeConfirm(ibt, d, confirm, "IBluetoothManager", log);
        } catch (Throwable t) {
            log.line("IBluetoothManager path failed: " + AdapterInfo.err(t));
            return false;
        }
    }

    private static boolean invokeConfirm(Object svc, BluetoothDevice d, boolean confirm, String tag, Log log) {
        boolean any = false;
        // (BluetoothDevice, boolean)
        any |= invokeOne(svc, "setPairingConfirmation",
                new Class[] { BluetoothDevice.class, boolean.class },
                new Object[] { d, Boolean.valueOf(confirm) }, tag + " (BluetoothDevice,boolean)", log);
        // (String, boolean)
        any |= invokeOne(svc, "setPairingConfirmation",
                new Class[] { String.class, boolean.class },
                new Object[] { Devices.address(d), Boolean.valueOf(confirm) }, tag + " (String,boolean)", log);
        return any;
    }

    private static boolean invokeOne(Object svc, String name, Class<?>[] types, Object[] args, String tag, Log log) {
        try {
            Method m = findMethod(svc.getClass(), name, types);
            if (m == null) {
                log.line(tag + ": method not present");
                return false;
            }
            m.setAccessible(true);
            Object r = m.invoke(svc, args);
            log.line(tag + " returned " + r);
            return Boolean.TRUE.equals(r);
        } catch (Throwable t) {
            Throwable c = t.getCause() != null ? t.getCause() : t;
            log.line(tag + " failed: " + AdapterInfo.err(c));
            return false;
        }
    }

    private static boolean tryServiceCall(String addr, boolean confirm, Log log) {
        int code = transactionCode("android.bluetooth.IBluetooth$Stub", "TRANSACTION_setPairingConfirmation");
        log.line("TRANSACTION_setPairingConfirmation=" + (code < 0 ? "not found" : String.valueOf(code)));
        if (code < 0) {
            // KitKat IBluetooth: scan declared TRANSACTION_ fields for diagnosis
            log.line("IBluetooth$Stub TRANSACTION fields: " + stubTransactions());
        }
        String[] services = { "bluetooth", "bluetooth_manager" };
        int[] codes = code > 0 ? new int[] { code } : new int[] { 27, 28, 29, 30, 26, 31, 32 };
        boolean any = false;
        for (int s = 0; s < services.length; s++) {
            for (int i = 0; i < codes.length; i++) {
                // with interface token, then device address, then confirm
                String cmd = "service call " + services[s] + " " + codes[i]
                        + " s16 android.bluetooth.IBluetooth s16 " + addr
                        + " i32 " + (confirm ? 1 : 0);
                String r = Shell.isUid0() ? Shell.run(cmd, 4000) : Shell.su(cmd, 4000);
                log.line("$ " + cmd + "\n  " + Privilege.oneLine(r));
                if (r != null && (r.contains("ROOTBT_OK") || looksTrueReply(r))) any = true;
            }
        }
        return any;
    }

    private static boolean tryAppProcess(Context ctx, String addr, int passkey, Log log) {
        String apk = ctx.getPackageCodePath();
        String helper = "com.nathan.btscanner.RootBt";
        String cmd = "CLASSPATH=" + apk + " /system/bin/app_process /system/bin " + helper
                + " confirm " + addr + (passkey >= 0 ? " " + passkey : "");
        File script = null;
        try {
            File dir = ctx.getFilesDir();
            script = new File(dir, "rootbt.sh");
            FileOutputStream out = new FileOutputStream(script);
            try {
                String sh = "#!/system/bin/sh\nexport CLASSPATH=" + apk + "\n"
                        + "if [ -x /system/bin/app_process32 ]; then AP=/system/bin/app_process32; "
                        + "else AP=/system/bin/app_process; fi\n"
                        + "exec $AP /system/bin " + helper + " confirm " + addr
                        + (passkey >= 0 ? " " + passkey : "") + "\n";
                out.write(sh.getBytes("UTF-8"));
            } finally { out.close(); }
            script.setExecutable(true, false);
            String r = Shell.isUid0()
                    ? Shell.run(new String[] { "sh", script.getAbsolutePath() }, 6000)
                    : Shell.su("sh " + script.getAbsolutePath(), 6000);
            log.line("app_process helper (" + script.getAbsolutePath() + "):\n  " + Privilege.oneLine(r));
            return r != null && r.contains("ROOTBT_OK");
        } catch (Throwable t) {
            log.line("app_process helper failed: " + AdapterInfo.err(t) + "  fallback cmd: " + cmd);
            String r = Shell.isUid0() ? Shell.run(cmd, 6000) : Shell.su(cmd, 6000);
            log.line("app_process direct:\n  " + Privilege.oneLine(r));
            return r != null && r.contains("ROOTBT_OK");
        }
    }

    private static boolean looksTrueReply(String r) {
        // Parcel reply from a boolean true often contains "00000001" as the result int
        // Be conservative: only treat as success if the service call clearly returned 1
        // and did not print an error. Many failures also contain hex. So we do not
        // use this as a hard success unless "Result: Parcel" has a trailing 1 and no Exception.
        if (r == null) return false;
        String s = r.toLowerCase();
        if (s.contains("exception") || s.contains("unknown transaction") || s.contains("not found")) return false;
        return false; // log only; don't claim success from an ambiguous parcel
    }

    static IBinder getService(String name) throws Exception {
        Class<?> sm = Class.forName("android.os.ServiceManager");
        Method m = sm.getMethod("getService", String.class);
        Object r = m.invoke(null, name);
        return (IBinder) r;
    }

    static Object asInterface(String stubClass, IBinder raw) {
        try {
            Class<?> stub = Class.forName(stubClass);
            Method as = stub.getMethod("asInterface", IBinder.class);
            return as.invoke(null, raw);
        } catch (Throwable t) {
            return null;
        }
    }

    static int transactionCode(String stubClass, String field) {
        try {
            Field f = Class.forName(stubClass).getDeclaredField(field);
            f.setAccessible(true);
            return f.getInt(null);
        } catch (Throwable t) {
            return -1;
        }
    }

    static String stubTransactions() {
        try {
            Class<?> c = Class.forName("android.bluetooth.IBluetooth$Stub");
            Field[] fs = c.getDeclaredFields();
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < fs.length; i++) {
                if (fs[i].getName().startsWith("TRANSACTION_")) {
                    fs[i].setAccessible(true);
                    if (sb.length() > 0) sb.append(", ");
                    sb.append(fs[i].getName()).append("=").append(fs[i].get(null));
                }
            }
            return sb.length() == 0 ? "(none)" : sb.toString();
        } catch (Throwable t) {
            return AdapterInfo.err(t);
        }
    }

    static Method findMethod(Class<?> c, String name, Class<?>[] types) {
        Class<?> cur = c;
        while (cur != null) {
            try {
                Method m = cur.getDeclaredMethod(name, types);
                return m;
            } catch (Throwable ignored) { }
            cur = cur.getSuperclass();
        }
        // interfaces
        try { return c.getMethod(name, types); } catch (Throwable ignored) { }
        return null;
    }

    static Object invokeNoArg(Object target, String name) {
        try {
            Method m = target.getClass().getMethod(name);
            m.setAccessible(true);
            return m.invoke(target);
        } catch (Throwable t) {
            return null;
        }
    }

    static String methodNames(Object o) {
        try {
            Method[] ms = o.getClass().getMethods();
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < ms.length; i++) {
                if (ms[i].getDeclaringClass() == Object.class) continue;
                if (sb.length() > 0) sb.append(", ");
                sb.append(ms[i].getName());
            }
            return sb.toString();
        } catch (Throwable t) {
            return AdapterInfo.err(t);
        }
    }

    static String safeInterface(IBinder raw) {
        try { return raw.getInterfaceDescriptor(); } catch (Throwable t) { return AdapterInfo.err(t); }
    }
}
