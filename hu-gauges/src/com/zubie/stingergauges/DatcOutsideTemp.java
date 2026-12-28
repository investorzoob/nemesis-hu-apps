package com.zubie.stingergauges;

import android.content.Context;
import android.os.Binder;
import android.os.IBinder;
import android.os.Parcel;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;

/**
 * Outside temperature, read passively from the climate service.
 *
 * On this Stinger firmware {@code DATCManager} has no {@code getAmbientTempF/C} getter.
 * The live value lives on {@code DatcStatus} ({@code getAmbientTempF/C}, both float) and is
 * pushed to listeners:
 *  - {@code DATCManager.addDATCListener(DATCListener)} → {@code onDatcStatus(DatcStatus)}
 *  - {@code DATCManager.addTemperatureListener(DATCTemperatureListener)} →
 *    {@code onOuterTempChanged(float, int)} and {@code onAllTemperatureChanged(...)}
 * Registration only adds this process to the service's callback list; nothing is sent to the car.
 *
 * Listeners are Java interfaces on some builds and classes on others. Interfaces are implemented
 * with a dynamic proxy (no HKMC SDK jar at compile time). If a type is a class, the same
 * callbacks are taken from the DATC binder ({@code IDATCListener}) instead, with transaction
 * codes looked up by name on this firmware.
 *
 * {@link #pause()} drops every listener so the climate service is not held while the car sleeps.
 */
final class DatcOutsideTemp {
    private DatcOutsideTemp() { }

    static final int STATE_NORMAL = 0xffff;
    static final int STATE_INVALID = 0xff;
    static final int STATE_ERROR = 0xfe;

    static volatile float tempF = Float.NaN;
    static volatile float raw = Float.NaN;
    static volatile String via = "";
    static volatile String status = "not tried yet";
    static volatile long lastPushAt;
    static volatile int pushes;

    private static Context app;
    private static volatile boolean paused;
    private static volatile boolean registered;
    private static long triedAt;
    private static Object datcMgr;
    private static Object datcListener, tempListener;
    private static IBinder registeredWith;
    private static Binder binderListener;
    private static Binder binderToken;

    static synchronized void start(Context c) {
        if (c != null) app = c.getApplicationContext();
        if (!paused) ensure();
    }

    /** Drop listeners (car asleep, source closed). Cached reading is kept until the next push. */
    static synchronized void pause() {
        paused = true;
        unregister();
        status = "paused (car off)";
    }

    static synchronized void resume() {
        paused = false;
        triedAt = 0;
        ensure();
    }

    /** Latest valid °F, or NaN. Re-registers at most once every 10 s if the listener dropped. */
    static float fahrenheit() {
        if (!paused) ensure();
        return tempF;
    }

    static boolean ok() { return !Float.isNaN(tempF); }

    private static void ensure() {
        if (paused || app == null) return;
        if (registered && binderAlive()) return;
        long now = System.currentTimeMillis();
        if (triedAt != 0 && now - triedAt < 10000) return;
        triedAt = now;
        register();
    }

    private static boolean binderAlive() {
        IBinder b = registeredWith;
        return registered && (b == null || b.isBinderAlive());
    }

    private static void register() {
        unregister();
        StringBuilder why = new StringBuilder();
        Object mgr = manager();
        datcMgr = mgr;
        boolean any = false;
        if (mgr != null) {
            any |= addMgrListener(mgr, "addDATCListener", "removeDATCListener",
                    new String[] { "com.hkmc.datc.DATCListener", "com.hkmc.datc.IDATCListener" }, true, why);
            any |= addMgrListener(mgr, "addTemperatureListener", "removeTemperatureListener",
                    new String[] { "com.hkmc.datc.DATCTemperatureListener" }, false, why);
        } else {
            why.append("DATCManager missing; ");
        }
        if (!any) any = registerBinder(why);
        registered = any;
        if (any) status = "listener registered, waiting for outside temp"
                + (why.length() == 0 ? "" : " (" + why + ")");
        else status = "not available: " + (why.length() == 0 ? "no DATC listener API" : why.toString());
    }

    /** DATCManager from VehicleInfoManager (the constructor can leave the service unbound). */
    private static Object manager() {
        try {
            Class<?> vimCls = Class.forName("com.hkmc.VehicleInfoManager");
            Object vim = vimCls.getMethod("getInstance", Context.class).invoke(null, app);
            if (vim != null) {
                String name = "datc";
                try {
                    Object f = vimCls.getField("DATC_SERVICE").get(null);
                    if (f instanceof String && ((String) f).length() > 0) name = (String) f;
                } catch (Throwable ignored) { }
                Object svc = VehicleSource.call(vim, "getService", name);
                if (svc != null) return svc;
            }
        } catch (Throwable ignored) { }
        try { return Class.forName("com.hkmc.datc.DATCManager").getConstructor(Context.class).newInstance(app); }
        catch (Throwable t) { return null; }
    }

    private static boolean addMgrListener(Object mgr, String add, String remove, String[] types,
                                          boolean datc, StringBuilder why) {
        Class<?> type = null;
        for (String n : types) {
            try { type = Class.forName(n); break; } catch (Throwable ignored) { }
        }
        if (type == null) { why.append(add).append(": listener class missing; "); return false; }
        Method addM = find(mgr.getClass(), add, type);
        if (addM == null) { why.append(add).append(" missing; "); return false; }
        Object listener;
        if (type.isInterface()) {
            listener = Proxy.newProxyInstance(type.getClassLoader(), new Class[] { type }, new Handler(datc));
        } else {
            // A class listener cannot be proxied. The binder path below still receives the same pushes.
            why.append(type.getSimpleName()).append(" is a class; ");
            return false;
        }
        try {
            addM.invoke(mgr, listener);
            if (datc) datcListener = listener; else tempListener = listener;
            return true;
        } catch (Throwable t) {
            why.append(add).append(" ").append(VehicleSource.why(t)).append("; ");
            return false;
        }
    }

    private static Method find(Class<?> cls, String name, Class<?> arg) {
        for (Method m : cls.getMethods()) {
            if (!m.getName().equals(name) || m.getParameterTypes().length != 1) continue;
            if (m.getParameterTypes()[0].isAssignableFrom(arg) || arg.isAssignableFrom(m.getParameterTypes()[0]))
                return m;
        }
        return null;
    }

    /** Fallback: register an IDATCListener binder. Transaction codes come from this firmware's Stub. */
    private static boolean registerBinder(StringBuilder why) {
        try {
            Class<?> sm = Class.forName("android.os.ServiceManager");
            IBinder svc = (IBinder) sm.getMethod("getService", String.class).invoke(null, "com.hkmc.micom.datc");
            if (svc == null) { why.append("DATC service missing; "); return false; }
            String desc = svc.getInterfaceDescriptor();
            if (!"com.hkmc.datc.IDATCService".equals(desc)) {
                why.append("DATC interface ").append(desc).append("; ");
                return false;
            }
            int txReg = txn("com.hkmc.datc.IDATCService$Stub", "registerDATCListener");
            if (txReg < 0) { why.append("registerDATCListener txn missing; "); return false; }
            if (binderListener == null) binderListener = new DatcBinder();
            if (binderToken == null) binderToken = new Binder();
            Parcel data = Parcel.obtain(), reply = Parcel.obtain();
            try {
                data.writeInterfaceToken("com.hkmc.datc.IDATCService");
                data.writeStrongBinder(binderListener);
                data.writeStrongBinder(binderToken);
                if (!svc.transact(txReg, data, reply, 0)) { why.append("registerDATCListener refused; "); return false; }
                reply.readException();
            } finally { data.recycle(); reply.recycle(); }
            registeredWith = svc;
            return true;
        } catch (Throwable t) {
            why.append("binder ").append(VehicleSource.why(t)).append("; ");
            return false;
        }
    }

    static int txn(String stub, String method) {
        try {
            Class<?> c = Class.forName(stub);
            for (String n : new String[] { "TRANSACTION_" + method, "TRANSACTION_" + method.replace("Datc", "DATC") }) {
                try {
                    Field f = c.getDeclaredField(n);
                    f.setAccessible(true);
                    return f.getInt(null);
                } catch (Throwable ignored) { }
            }
        } catch (Throwable ignored) { }
        return -1;
    }

    private static synchronized void unregister() {
        Object mgr = datcMgr;
        if (mgr != null && datcListener != null)
            invokeRemove(mgr, "removeDATCListener", datcListener);
        if (mgr != null && tempListener != null)
            invokeRemove(mgr, "removeTemperatureListener", tempListener);
        datcListener = tempListener = null;
        IBinder svc = registeredWith;
        registeredWith = null;
        registered = false;
        if (svc != null && binderListener != null) {
            int tx = txn("com.hkmc.datc.IDATCService$Stub", "unregisterDATCListener");
            if (tx >= 0) {
                Parcel data = Parcel.obtain(), reply = Parcel.obtain();
                try {
                    data.writeInterfaceToken("com.hkmc.datc.IDATCService");
                    data.writeStrongBinder(binderListener);
                    data.writeStrongBinder(binderToken != null ? binderToken : new Binder());
                    svc.transact(tx, data, reply, 0);
                    reply.readException();
                } catch (Throwable ignored) {
                } finally { data.recycle(); reply.recycle(); }
            }
        }
    }

    private static void invokeRemove(Object mgr, String name, Object listener) {
        try {
            Method m = find(mgr.getClass(), name, listener.getClass());
            if (m == null) {
                for (Method x : mgr.getClass().getMethods())
                    if (x.getName().equals(name) && x.getParameterTypes().length == 1) { m = x; break; }
            }
            if (m != null) m.invoke(mgr, listener);
        } catch (Throwable ignored) { }
    }

    static void takeStatus(Object st) {
        if (st == null) return;
        Object f = VehicleSource.call(st, "getAmbientTempF");
        Object c = VehicleSource.call(st, "getAmbientTempC");
        Integer sf = intOrNull(VehicleSource.call(st, "getAmbientTempStateF"));
        Integer sc = intOrNull(VehicleSource.call(st, "getAmbientTempStateC"));
        Double fv = VehicleSource.num(f), cv = VehicleSource.num(c);
        if (fv != null && validF(fv, sf)) { accept(fv.floatValue(), fv.floatValue(), "DatcStatus.getAmbientTempF"); return; }
        if (cv != null && validC(cv, sc)) accept((float) (cv * 1.8 + 32), cv.floatValue(), "DatcStatus.getAmbientTempC x1.8+32");
    }

    static void takeOuter(float temp, int unit) {
        if (unit == 1 && validF(temp, null)) accept(temp, temp, "DATCTemperatureListener.onOuterTempChanged °F");
        else if (unit == 0 && validC(temp, null)) accept(temp * 1.8f + 32f, temp, "DATCTemperatureListener.onOuterTempChanged °C");
        else if (validF(temp, null)) accept(temp, temp, "DATCTemperatureListener.onOuterTempChanged");
        else if (validC(temp, null)) accept(temp * 1.8f + 32f, temp, "DATCTemperatureListener.onOuterTempChanged °C");
    }

    static void takeAll(Object[] a) {
        if (a == null || a.length < 12) return;
        Double c = VehicleSource.num(a[8]), f = VehicleSource.num(a[10]);
        Integer sc = intOrNull(a[9]), sf = intOrNull(a[11]);
        if (f != null && validF(f, sf)) { accept(f.floatValue(), f.floatValue(), "DATCTemperatureListener.onAllTemperatureChanged °F"); return; }
        if (c != null && validC(c, sc)) accept((float) (c * 1.8 + 32), c.floatValue(), "DATCTemperatureListener.onAllTemperatureChanged °C");
    }

    static void accept(float f, float rawVal, String source) {
        if (Float.isNaN(f) || f <= -60f || f >= 160f) return;
        tempF = f;
        raw = rawVal;
        via = source;
        lastPushAt = System.currentTimeMillis();
        pushes++;
        status = "listener " + source + " " + f + " °F";
    }

    /** °F in the climate controller's range. State 0xffff is normal; 0xff / 0xfe are not. */
    static boolean validF(double v, Integer state) {
        if (Double.isNaN(v) || v <= -40 || v >= 140 || v == 100000) return false;
        return stateOk(state);
    }

    static boolean validC(double v, Integer state) {
        if (Double.isNaN(v) || v <= -40 || v >= 60 || v == 100000) return false;
        return stateOk(state);
    }

    static boolean stateOk(Integer state) {
        if (state == null) return true;
        int s = state.intValue();
        if (s == STATE_INVALID || s == STATE_ERROR || s == 255 || s == 254) return false;
        return true;
    }

    private static Integer intOrNull(Object o) {
        if (o instanceof Number) return ((Number) o).intValue();
        return null;
    }

    /** Proxy handler for DATCListener / DATCTemperatureListener. Other callbacks are ignored. */
    private static final class Handler implements InvocationHandler {
        private final boolean datc;
        Handler(boolean datc) { this.datc = datc; }
        @Override public Object invoke(Object proxy, Method method, Object[] args) {
            String n = method.getName();
            try {
                if ("equals".equals(n)) return proxy == (args == null ? null : args[0]);
                if ("hashCode".equals(n)) return System.identityHashCode(proxy);
                if ("toString".equals(n)) return "StingerGauges." + (datc ? "DATCListener" : "DATCTemperatureListener");
                if (args != null) {
                    if ("onDatcStatus".equals(n) || "onDATCStatus".equals(n)) takeStatus(args[0]);
                    else if ("onOuterTempChanged".equals(n) && args.length >= 1) {
                        float t = ((Number) args[0]).floatValue();
                        int u = args.length >= 2 && args[1] instanceof Number ? ((Number) args[1]).intValue() : -1;
                        takeOuter(t, u);
                    } else if ("onAllTemperatureChanged".equals(n) || "onTemperatureInformation".equals(n)) {
                        takeAll(flatten(args));
                    }
                }
            } catch (Throwable ignored) { }
            return zero(method.getReturnType());
        }
    }

    /** onTemperatureInformation may arrive as 7–8 (float,int) pairs rather than 17 separate args. */
    static Object[] flatten(Object[] args) {
        if (args == null) return null;
        if (args.length >= 12) return args;
        return args;
    }

    private static Object zero(Class<?> t) {
        if (t == Void.TYPE || t == null) return null;
        if (t == Boolean.TYPE) return Boolean.FALSE;
        if (t == Integer.TYPE) return 0;
        if (t == Float.TYPE) return 0f;
        if (t == Long.TYPE) return 0L;
        if (t == Double.TYPE) return 0d;
        if (t == Short.TYPE) return (short) 0;
        if (t == Byte.TYPE) return (byte) 0;
        if (t == Character.TYPE) return (char) 0;
        return null;
    }

    /**
     * IDATCListener binder. Only onDatcStatus / onDATCStatus is decoded (DatcStatus parcel);
     * every other callback is acknowledged and ignored.
     */
    private static final class DatcBinder extends Binder {
        private final int txStatus;
        private final int txTemp;
        DatcBinder() {
            attachInterface(null, "com.hkmc.datc.IDATCListener");
            int s = txn("com.hkmc.datc.IDATCListener$Stub", "onDatcStatus");
            if (s < 0) s = txn("com.hkmc.datc.IDATCListener$Stub", "onDATCStatus");
            txStatus = s;
            txTemp = txn("com.hkmc.datc.IDATCListener$Stub", "onTemperatureInformation");
        }
        @Override protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) {
            try {
                if (code == INTERFACE_TRANSACTION) {
                    if (reply != null) reply.writeString("com.hkmc.datc.IDATCListener");
                    return true;
                }
                if (code >= FIRST_CALL_TRANSACTION && code <= LAST_CALL_TRANSACTION) {
                    data.enforceInterface("com.hkmc.datc.IDATCListener");
                    if (txStatus >= 0 && code == txStatus) readStatus(data);
                    else if (txTemp >= 0 && code == txTemp) readTemps(data);
                    if (reply != null) reply.writeNoException();
                    return true;
                }
                return super.onTransact(code, data, reply, flags);
            } catch (Throwable t) { return false; }
        }

        private static void readStatus(Parcel data) {
            try {
                if (data.readInt() == 0) return;
                Class<?> cls = Class.forName("com.hkmc.datc.DatcStatus");
                Object creator = cls.getField("CREATOR").get(null);
                Object st = creator.getClass().getMethod("createFromParcel", Parcel.class).invoke(creator, data);
                takeStatus(st);
            } catch (Throwable ignored) { }
        }

        /** onTemperatureInformation: pairs of (float value, int state). Outside is the 5th pair when present. */
        private static void readTemps(Parcel data) {
            try {
                float[] v = new float[8];
                int[] s = new int[8];
                int n = 0;
                while (n < 8 && data.dataAvail() >= 8) {
                    v[n] = data.readFloat();
                    s[n] = data.readInt();
                    n++;
                }
                // Common layouts: DrC, DrF, PsC, PsF, OutC, OutF, ...  or C/state F/state per zone.
                if (n >= 6) {
                    if (validF(v[5], s[5])) accept(v[5], v[5], "IDATCListener.onTemperatureInformation °F");
                    else if (validC(v[4], s[4])) accept(v[4] * 1.8f + 32f, v[4], "IDATCListener.onTemperatureInformation °C");
                    else if (validF(v[5], null)) accept(v[5], v[5], "IDATCListener.onTemperatureInformation °F");
                }
            } catch (Throwable ignored) { }
        }
    }
}
