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
    static final int START_GRACE_MS = 3500;
    static final int FINISH_GRACE_MS = 4000;
    static final int RETRY_PAUSE_MS = 1000;
    static final int MAX_TRIES = 3;

    private final Context ctx;
    private final Handler h = new Handler(Looper.getMainLooper());
    private BroadcastReceiver rx;
    private Listener listener;
    private boolean running, discStarted, discFinished, refused, accepted, ending;
    private String refuseReason = "";
    private int tryNo;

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
        listener = l;
        discStarted = discFinished = refused = accepted = ending = false;
        refuseReason = "";
        tryNo = 0;
        rx = new BroadcastReceiver() {
            public void onReceive(Context c, Intent i) {
                String act = i.getAction();
                if (BluetoothAdapter.ACTION_DISCOVERY_STARTED.equals(act)) {
                    discStarted = true;
                    accepted = true;
                    h.removeCallbacks(startGrace);
                    h.removeCallbacks(scanTimeout);
                    h.postDelayed(scanTimeout, SCAN_MS);
                    phase("Classic discovery started (ACTION_DISCOVERY_STARTED)");
                    return;
                }
                if (BluetoothAdapter.ACTION_DISCOVERY_FINISHED.equals(act)) {
                    discFinished = true;
                    phase("Classic discovery finished (ACTION_DISCOVERY_FINISHED)");
                    // Ignore FINISHED from cancelDiscovery during a retry; only
                    // end the scan after a real start, or when we are winding down.
                    if (discStarted || ending) closeOut();
                    return;
                }
                if (!BluetoothDevice.ACTION_FOUND.equals(act)) return;
                BluetoothDevice d = i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
                if (d == null) return;
                short rssi = i.getShortExtra(BluetoothDevice.EXTRA_RSSI, (short) 0);
                if (listener != null) listener.onFound(d, rssi, Devices.line(d, rssi, false));
            }
        };

        try {
            IntentFilter f = new IntentFilter(BluetoothDevice.ACTION_FOUND);
            f.addAction(BluetoothAdapter.ACTION_DISCOVERY_STARTED);
            f.addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED);
            ctx.registerReceiver(rx, f);
        } catch (Throwable t) {
            refused = true;
            refuseReason = AdapterInfo.err(t);
            phase("Classic scan REFUSED: " + refuseReason);
            closeOut();
            return;
        }
        cancelDiscovery(a, "before startDiscovery");
        beginTry();
    }

    void stop(Listener l) {
        if (!running) return;
        if (l != null) listener = l;
        h.removeCallbacks(startGrace);
        h.removeCallbacks(retryPause);
        h.removeCallbacks(scanTimeout);
        ending = true;
        phase("Classic scan stopping — cancelDiscovery and wait for FINISHED…");
        cancelDiscovery(AdapterInfo.adapter(ctx), "stop");
        h.removeCallbacks(finishGrace);
        h.postDelayed(finishGrace, FINISH_GRACE_MS);
    }

    private void beginTry() {
        if (!running) return;
        tryNo++;
        discStarted = discFinished = false;
        BluetoothAdapter a = AdapterInfo.adapter(ctx);
        if (a == null) {
            refused = true;
            refuseReason = "no adapter";
            closeOut();
            return;
        }
        if (tryNo > 1) cancelDiscovery(a, "before retry " + tryNo);
        boolean ok;
        try {
            ok = a.startDiscovery();
        } catch (Throwable t) {
            ok = false;
            refused = true;
            refuseReason = AdapterInfo.err(t);
        }
        if (ok) accepted = true;
        if (!ok) {
            if (tryNo < MAX_TRIES) {
                phase("startDiscovery() returned false, retry " + tryNo + "/" + (MAX_TRIES - 1) + " in "
                        + RETRY_PAUSE_MS + " ms…");
                h.removeCallbacks(retryPause);
                h.postDelayed(retryPause, RETRY_PAUSE_MS);
                return;
            }
            refused = true;
            if (refuseReason.length() == 0) refuseReason = "startDiscovery() returned false";
            phase("Classic scan REFUSED: " + refuseReason);
            closeOut();
            return;
        }
        phase("Classic scan running (startDiscovery=true, try " + tryNo + "/" + MAX_TRIES + ")…");
        h.removeCallbacks(startGrace);
        h.removeCallbacks(scanTimeout);
        h.postDelayed(startGrace, START_GRACE_MS);
        h.postDelayed(scanTimeout, SCAN_MS);
    }

    private final Runnable retryPause = new Runnable() {
        public void run() { beginTry(); }
    };

    private final Runnable startGrace = new Runnable() {
        public void run() {
            if (!running || discStarted || discFinished) return;
            h.removeCallbacks(scanTimeout);
            if (tryNo < MAX_TRIES) {
                phase("ACTION_DISCOVERY_STARTED never arrived, cancel and retry "
                        + tryNo + "/" + (MAX_TRIES - 1) + "…");
                cancelDiscovery(AdapterInfo.adapter(ctx), "retry because STARTED missing");
                h.removeCallbacks(retryPause);
                h.postDelayed(retryPause, RETRY_PAUSE_MS);
            } else {
                refuseReason = "startDiscovery returned true, but ACTION_DISCOVERY_STARTED never arrived after "
                        + tryNo + " tries";
                phase(refuseReason);
                cancelThenWaitForFinished();
            }
        }
    };

    private final Runnable scanTimeout = new Runnable() {
        public void run() {
            if (!running) return;
            if (discFinished) { closeOut(); return; }
            phase("Classic scan timer elapsed, cancelDiscovery and wait for FINISHED…");
            cancelThenWaitForFinished();
        }
    };

    private final Runnable finishGrace = new Runnable() {
        public void run() {
            if (!running) return;
            if (!discFinished) phase("ACTION_DISCOVERY_FINISHED did not arrive after cancelDiscovery");
            closeOut();
        }
    };

    private void cancelThenWaitForFinished() {
        ending = true;
        h.removeCallbacks(startGrace);
        h.removeCallbacks(retryPause);
        h.removeCallbacks(scanTimeout);
        cancelDiscovery(AdapterInfo.adapter(ctx), "end of scan");
        if (discFinished) { closeOut(); return; }
        h.removeCallbacks(finishGrace);
        h.postDelayed(finishGrace, FINISH_GRACE_MS);
    }

    private void cancelDiscovery(BluetoothAdapter a, String why) {
        try {
            if (a != null) a.cancelDiscovery();
        } catch (Throwable t) {
            phase("cancelDiscovery (" + why + ") failed: " + AdapterInfo.err(t));
        }
    }

    private void closeOut() {
        if (!running) return;
        running = false;
        h.removeCallbacksAndMessages(null);
        cancelDiscovery(AdapterInfo.adapter(ctx), "close");
        try { if (rx != null) ctx.unregisterReceiver(rx); } catch (Throwable ignored) { }
        rx = null;
        String reason;
        if (refused) reason = refuseReason;
        else if (!discStarted) {
            reason = refuseReason.length() > 0 ? refuseReason
                    : "startDiscovery returned true, but ACTION_DISCOVERY_STARTED never arrived";
        } else if (discFinished) reason = "ok";
        else reason = "ok (scan ended before ACTION_DISCOVERY_FINISHED)";
        Listener l = listener;
        listener = null;
        if (l != null) l.onDone(discStarted, discFinished, refused, reason);
    }

    private void phase(String s) {
        if (listener != null) listener.onPhase(s);
    }
}
