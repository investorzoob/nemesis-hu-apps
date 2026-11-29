package com.nathan.btscanner;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;

/** BLE scan via the API 18 startLeScan / stopLeScan methods. */
final class BleScan18 {
    interface Listener {
        void onPhase(String phase);
        void onFound(BluetoothDevice d, int rssi, String line);
        void onDone(boolean started, int tries, String detail);
    }

    static final int SCAN_MS = 10000;
    private final Context ctx;
    private final Handler h = new Handler(Looper.getMainLooper());
    private boolean running;
    private BluetoothAdapter.LeScanCallback cb;

    BleScan18(Context ctx) { this.ctx = ctx.getApplicationContext(); }

    boolean running() { return running; }

    void start(final Listener l) {
        if (running) { l.onPhase("startLeScan already running"); return; }
        final BluetoothAdapter a = AdapterInfo.adapter(ctx);
        if (a == null) { l.onDone(false, 0, "no adapter"); return; }
        try {
            if (!a.isEnabled()) { l.onDone(false, 0, "Bluetooth is off"); return; }
        } catch (Throwable t) { l.onDone(false, 0, "isEnabled failed: " + AdapterInfo.err(t)); return; }

        boolean feat;
        try { feat = ctx.getPackageManager().hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE); }
        catch (Throwable t) { feat = false; }
        l.onPhase("FEATURE_BLUETOOTH_LE=" + feat + "  GATT=" + AdapterInfo.gattStatus(a)
                + "  startLeScan method present=" + hasStartLeScan());

        try { a.cancelDiscovery(); } catch (Throwable ignored) { }

        running = true;
        cb = new BluetoothAdapter.LeScanCallback() {
            public void onLeScan(final BluetoothDevice d, final int rssi, byte[] rec) {
                if (d == null) return;
                h.post(new Runnable() {
                    public void run() { l.onFound(d, rssi, Devices.line(d, rssi, true)); }
                });
            }
        };

        // HU Gauges v0.5: wait briefly after cancelDiscovery, then try up to 3 times.
        final int[] tries = { 0 };
        h.postDelayed(new Runnable() {
            public void run() {
                if (!running) return;
                tries[0]++;
                boolean ok;
                String err = "";
                try {
                    ok = a.startLeScan(cb);
                } catch (Throwable t) {
                    ok = false;
                    err = AdapterInfo.err(t);
                }
                if (!ok && tries[0] < 3) {
                    l.onPhase("startLeScan returned " + (err.length() == 0 ? "false" : "threw " + err)
                            + ", retry " + tries[0] + "/2…");
                    h.postDelayed(this, 1000);
                    return;
                }
                if (!ok) {
                    running = false;
                    l.onDone(false, tries[0], "startLeScan refused " + tries[0] + " times"
                            + (err.length() == 0 ? " (returned false)" : " (" + err + ")")
                            + "; GATT=" + AdapterInfo.gattStatus(a));
                    return;
                }
                l.onPhase("startLeScan=true (try " + tries[0] + "), scanning…");
                h.postDelayed(new Runnable() {
                    public void run() { finish(a, l, true, tries[0], "startLeScan ran"); }
                }, SCAN_MS);
            }
        }, 1500);
    }

    void stop(Listener l) {
        if (!running) return;
        h.removeCallbacksAndMessages(null);
        finish(AdapterInfo.adapter(ctx), l, true, 0, "stopped by user");
    }

    private void finish(BluetoothAdapter a, Listener l, boolean started, int tries, String detail) {
        if (!running && a == null) return;
        running = false;
        try { if (a != null && cb != null) a.stopLeScan(cb); } catch (Throwable ignored) { }
        cb = null;
        l.onDone(started, tries, detail);
    }

    static boolean hasStartLeScan() {
        try {
            BluetoothAdapter.class.getMethod("startLeScan", BluetoothAdapter.LeScanCallback.class);
            return true;
        } catch (Throwable t) { return false; }
    }
}
