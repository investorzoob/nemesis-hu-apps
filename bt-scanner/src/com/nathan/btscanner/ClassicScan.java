package com.nathan.btscanner;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Handler;
import android.os.Looper;

/** Classic Bluetooth discovery (startDiscovery + ACTION_FOUND). */
final class ClassicScan {
    interface Listener {
        void onPhase(String phase);
        void onFound(BluetoothDevice d, int rssi, String line);
        void onDone(boolean started, boolean finished, boolean refused, String reason);
    }

    static final int SCAN_MS = 12000;
    private final Context ctx;
    private final Handler h = new Handler(Looper.getMainLooper());
    private BroadcastReceiver rx;
    private boolean running, discStarted, discFinished, refused;
    private String refuseReason = "";

    ClassicScan(Context ctx) { this.ctx = ctx.getApplicationContext(); }

    boolean running() { return running; }

    void start(final Listener l) {
        if (running) { l.onPhase("Classic scan already running"); return; }
        BluetoothAdapter a = AdapterInfo.adapter(ctx);
        if (a == null) { l.onDone(false, false, true, "no adapter"); return; }
        try {
            if (!a.isEnabled()) { l.onDone(false, false, true, "Bluetooth is off"); return; }
        } catch (Throwable t) { l.onDone(false, false, true, "isEnabled failed: " + AdapterInfo.err(t)); return; }

        running = true;
        discStarted = discFinished = refused = false;
        refuseReason = "";
        rx = new BroadcastReceiver() {
            public void onReceive(Context c, Intent i) {
                String act = i.getAction();
                if (BluetoothAdapter.ACTION_DISCOVERY_STARTED.equals(act)) {
                    discStarted = true;
                    l.onPhase("Classic discovery started (ACTION_DISCOVERY_STARTED)");
                    return;
                }
                if (BluetoothAdapter.ACTION_DISCOVERY_FINISHED.equals(act)) {
                    discFinished = true;
                    l.onPhase("Classic discovery finished (ACTION_DISCOVERY_FINISHED)");
                    return;
                }
                if (!BluetoothDevice.ACTION_FOUND.equals(act)) return;
                BluetoothDevice d = i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
                if (d == null) return;
                short rssi = i.getShortExtra(BluetoothDevice.EXTRA_RSSI, (short) 0);
                l.onFound(d, rssi, Devices.line(d, rssi, false));
            }
        };

        boolean ok;
        try {
            IntentFilter f = new IntentFilter(BluetoothDevice.ACTION_FOUND);
            f.addAction(BluetoothAdapter.ACTION_DISCOVERY_STARTED);
            f.addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED);
            ctx.registerReceiver(rx, f);
            ok = a.startDiscovery();
        } catch (Throwable t) {
            ok = false;
            refused = true;
            refuseReason = AdapterInfo.err(t);
        }
        if (!ok && !refused) {
            refused = true;
            refuseReason = "startDiscovery() returned false";
        }
        if (refused) {
            l.onPhase("Classic scan REFUSED: " + refuseReason);
            finish(a, l);
            return;
        }
        l.onPhase("Classic scan running (startDiscovery=true)…");
        h.postDelayed(new Runnable() {
            public void run() { finish(AdapterInfo.adapter(ctx), l); }
        }, SCAN_MS);
    }

    void stop(Listener l) {
        if (!running) return;
        h.removeCallbacksAndMessages(null);
        finish(AdapterInfo.adapter(ctx), l);
    }

    private void finish(BluetoothAdapter a, Listener l) {
        if (!running) return;
        running = false;
        try { if (a != null) a.cancelDiscovery(); } catch (Throwable ignored) { }
        try { if (rx != null) ctx.unregisterReceiver(rx); } catch (Throwable ignored) { }
        rx = null;
        String reason;
        if (refused) reason = refuseReason;
        else if (!discStarted) reason = "startDiscovery returned true, but ACTION_DISCOVERY_STARTED never arrived";
        else reason = "ok";
        l.onDone(discStarted, discFinished, refused, reason);
    }
}
