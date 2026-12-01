package com.zubie.stingergauges;

import android.os.Binder;
import android.os.IBinder;
import android.os.Parcel;

/**
 * Drive mode, read passively. The BCM service (com.hkmc.micom.bcm, IBCMService) pushes its cached
 * drive mode to every registered IBCMListener once on registration and again on every change
 * (onDriveModeChanged(int), listener transaction 0x11). Values: BCMConstants.DriveMode
 * 0 DEFAULT, 1 NORMAL, 2 SPORT, 3 ECO, 4 SNOW.
 *
 * We deliberately do NOT call IBCMService.getDriveMode() (txn 0xc): despite its name it is a void
 * call that sends a MICOM command and can pop up the drive-mode OSD. Registering a listener only
 * adds us to the service's local callback list; nothing is sent to the car. This is the same
 * method egmp-aa-ev-feat (docs/DATA-SOURCES.md) proved on GEN3 head units.
 *
 * This is the only raw binder transaction in the app, and it is pinned to one service, one
 * interface token and one transaction code.
 */
final class BcmDriveMode {
    private BcmDriveMode() { }
    static final String SERVICE = "com.hkmc.micom.bcm";
    static final String TOKEN = "com.hkmc.bcm.IBCMService";
    static final String LISTENER = "com.hkmc.bcm.IBCMListener";
    static final int TX_REGISTER_LISTENER = 1;   // registerBCMListener(IBCMListener, IBinder)
    static final int LTX_ON_DRIVE_MODE_CHANGED = 0x11;

    static volatile int mode = -1;
    static volatile long lastPushAt, registeredAt, triedAt;
    static volatile int pushes;
    static volatile String status = "not tried yet";
    private static volatile IBinder registeredWith;
    private static Binder listener;

    /** Last pushed mode, or -1. Registers (again) at most once a minute if not registered. */
    static int poll() {
        try {
            IBinder reg = registeredWith;
            if (reg == null || !reg.isBinderAlive()) {
                long n = System.currentTimeMillis();
                if (triedAt == 0 || n - triedAt >= 60000) { triedAt = n; register(); }
            }
        } catch (Throwable ignored) { }
        return mode;
    }

    private static void register() {
        try {
            Class<?> sm = Class.forName("android.os.ServiceManager");
            IBinder bcm = (IBinder) sm.getMethod("getService", String.class).invoke(null, SERVICE);
            if (bcm == null) { status = "BCM service not found"; return; }
            String desc = bcm.getInterfaceDescriptor();
            if (!TOKEN.equals(desc)) { status = "BCM service has unexpected interface " + desc; return; }
            if (listener == null) listener = new Listener();
            Parcel data = Parcel.obtain(), reply = Parcel.obtain();
            try {
                data.writeInterfaceToken(TOKEN);
                data.writeStrongBinder(listener);
                data.writeStrongBinder(new Binder());
                if (!bcm.transact(TX_REGISTER_LISTENER, data, reply, 0)) { status = "register refused"; return; }
                reply.readException();
            } finally { data.recycle(); reply.recycle(); }
            registeredWith = bcm;
            registeredAt = System.currentTimeMillis();
            status = "listener registered, waiting for a push (start the engine and turn the drive-mode knob once)";
        } catch (Throwable t) {
            status = "not available: " + t.getClass().getSimpleName();
        }
    }

    /** Only onDriveModeChanged(int) is read; every other (void) callback is acknowledged and ignored. */
    private static final class Listener extends Binder {
        @Override protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) {
            try {
                if (code >= FIRST_CALL_TRANSACTION && code <= LAST_CALL_TRANSACTION) {
                    if (code == LTX_ON_DRIVE_MODE_CHANGED) {
                        data.enforceInterface(LISTENER);
                        int m = data.readInt();
                        mode = m >= 0 && m <= 0xff ? m : -1;
                        lastPushAt = System.currentTimeMillis();
                        pushes++;
                        status = "listener registered, last push " + m + " (" + Sig.modeName(m) + ")";
                    }
                    if (reply != null) reply.writeNoException();
                    return true;
                }
                return super.onTransact(code, data, reply, flags);
            } catch (Throwable t) { return false; }
        }
    }
}
