package com.nathan.btscanner;

import android.annotation.TargetApi;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import java.util.List;

/**
 * BLE scan via BluetoothLeScanner (API 21+). Loaded only when MainActivity sees SDK_INT >= 21
 * or Class.forName succeeds, so it never loads on a stock API 19 runtime.
 */
@TargetApi(21)
final class BleScan21 {
    interface Listener {
        void onPhase(String phase);
        void onFound(BluetoothDevice d, int rssi, String line);
        void onDone(boolean started, String detail);
    }

    static final int SCAN_MS = 10000;
    private final Context ctx;
    private final Handler h = new Handler(Looper.getMainLooper());
    private boolean running;
    private BluetoothLeScanner scanner;
    private ScanCallback cb;

    BleScan21(Context ctx) { this.ctx = ctx.getApplicationContext(); }

    boolean running() { return running; }

    static String availability() {
        if (Build.VERSION.SDK_INT < 21) {
            try {
                Class.forName("android.bluetooth.le.BluetoothLeScanner");
                return "API is " + Build.VERSION.SDK_INT + " but BluetoothLeScanner class is unexpectedly present";
            } catch (Throwable t) {
                return "not present (API " + Build.VERSION.SDK_INT + " < 21, " + t.getClass().getSimpleName() + ")";
            }
        }
        return "API " + Build.VERSION.SDK_INT + " >= 21, class should be available";
    }

    void start(final Listener l) {
        if (running) { l.onPhase("BluetoothLeScanner already running"); return; }
        final BluetoothAdapter a = AdapterInfo.adapter(ctx);
        if (a == null) { l.onDone(false, "no adapter"); return; }
        try {
            if (!a.isEnabled()) { l.onDone(false, "Bluetooth is off"); return; }
        } catch (Throwable t) { l.onDone(false, "isEnabled failed: " + AdapterInfo.err(t)); return; }

        try { a.cancelDiscovery(); } catch (Throwable ignored) { }

        try {
            scanner = a.getBluetoothLeScanner();
        } catch (Throwable t) {
            l.onDone(false, "getBluetoothLeScanner() threw " + AdapterInfo.err(t));
            return;
        }
        if (scanner == null) {
            l.onDone(false, "getBluetoothLeScanner() returned null");
            return;
        }

        cb = new ScanCallback() {
            public void onScanResult(int callbackType, ScanResult result) {
                if (result == null || result.getDevice() == null) return;
                final BluetoothDevice d = result.getDevice();
                final int rssi = result.getRssi();
                h.post(new Runnable() {
                    public void run() { l.onFound(d, rssi, Devices.line(d, rssi, true)); }
                });
            }
            public void onBatchScanResults(List<ScanResult> results) {
                if (results == null) return;
                for (ScanResult r : results) onScanResult(0, r);
            }
            public void onScanFailed(final int errorCode) {
                h.post(new Runnable() {
                    public void run() {
                        running = false;
                        l.onDone(false, "onScanFailed errorCode=" + errorCode + " (" + failName(errorCode) + ")");
                    }
                });
            }
        };

        running = true;
        try {
            ScanSettings settings = new ScanSettings.Builder()
                    .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                    .build();
            scanner.startScan(null, settings, cb);
            l.onPhase("BluetoothLeScanner.startScan returned (no exception), SCAN_MODE_LOW_LATENCY…");
        } catch (Throwable t) {
            running = false;
            l.onDone(false, "startScan threw " + AdapterInfo.err(t));
            return;
        }
        h.postDelayed(new Runnable() {
            public void run() { finish(l, true, "BluetoothLeScanner ran"); }
        }, SCAN_MS);
    }

    void stop(Listener l) {
        if (!running) return;
        h.removeCallbacksAndMessages(null);
        finish(l, true, "stopped by user");
    }

    private void finish(Listener l, boolean started, String detail) {
        running = false;
        try { if (scanner != null && cb != null) scanner.stopScan(cb); } catch (Throwable ignored) { }
        scanner = null;
        cb = null;
        l.onDone(started, detail);
    }

    static String failName(int code) {
        switch (code) {
            case 1: return "SCAN_FAILED_ALREADY_STARTED";
            case 2: return "SCAN_FAILED_APPLICATION_REGISTRATION_FAILED";
            case 3: return "SCAN_FAILED_INTERNAL_ERROR";
            case 4: return "SCAN_FAILED_FEATURE_UNSUPPORTED";
            case 5: return "SCAN_FAILED_OUT_OF_HARDWARE_RESOURCES";
            default: return "unknown";
        }
    }
}
