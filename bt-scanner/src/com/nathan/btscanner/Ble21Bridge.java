package com.nathan.btscanner;

import android.bluetooth.BluetoothDevice;
import android.content.Context;

/**
 * Entry point for BluetoothLeScanner, loaded only via Class.forName after that
 * Android class is confirmed present, so MainActivity stays verifiable on API 19.
 */
public final class Ble21Bridge {
    private Ble21Bridge() { }

    public static Object create(Context ctx) { return new BleScan21(ctx); }

    public static boolean running(Object handle) {
        return handle instanceof BleScan21 && ((BleScan21) handle).running();
    }

    public static void start(Object handle, final ScanHooks hooks) {
        ((BleScan21) handle).start(new BleScan21.Listener() {
            public void onPhase(String phase) { hooks.onPhase(phase); }
            public void onFound(BluetoothDevice d, int rssi, String line) { hooks.onFound(d, rssi, line); }
            public void onDone(boolean started, String detail) { hooks.onDone(started, detail); }
        });
    }

    public static void stop(Object handle) {
        if (!(handle instanceof BleScan21)) return;
        ((BleScan21) handle).stop(new BleScan21.Listener() {
            public void onPhase(String phase) { }
            public void onFound(BluetoothDevice d, int rssi, String line) { }
            public void onDone(boolean started, String detail) { }
        });
    }
}
