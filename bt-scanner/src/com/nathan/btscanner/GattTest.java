package com.nathan.btscanner;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothProfile;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.util.List;
import java.util.UUID;

/** GATT connect test: connect, discover services, list UUIDs, disconnect. */
final class GattTest {
    interface Listener {
        void onLine(String line);
        void onDone(boolean ok, String summary);
    }

    static final int TIMEOUT_MS = 15000;

    static void run(final Context ctx, final String address, final Listener l) {
        final Handler h = new Handler(Looper.getMainLooper());
        h.post(new Runnable() {
            public void run() { start(ctx, address, l, h); }
        });
    }

    private static void start(Context ctx, String address, final Listener l, final Handler h) {
        BluetoothAdapter a = AdapterInfo.adapter(ctx);
        if (a == null) { l.onDone(false, "no adapter"); return; }
        try { a.cancelDiscovery(); } catch (Throwable ignored) { }
        l.onLine("GATT status before connect: " + AdapterInfo.gattStatus(a));

        BluetoothDevice d;
        try { d = a.getRemoteDevice(address); }
        catch (Throwable t) { l.onDone(false, "getRemoteDevice failed: " + AdapterInfo.err(t)); return; }

        final boolean[] done = { false };
        final BluetoothGatt[] gattHold = { null };

        final Runnable timeout = new Runnable() {
            public void run() {
                if (done[0]) return;
                done[0] = true;
                try { if (gattHold[0] != null) gattHold[0].close(); } catch (Throwable ignored) { }
                l.onDone(false, "GATT timed out after " + (TIMEOUT_MS / 1000) + "s with no connection");
            }
        };

        BluetoothGattCallback cb = new BluetoothGattCallback() {
            public void onConnectionStateChange(BluetoothGatt gatt, int status, int newState) {
                l.onLine("GATT onConnectionStateChange status=" + status + " newState=" + stateName(newState));
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    h.post(new Runnable() { public void run() {
                        try {
                            boolean ok = gatt.discoverServices();
                            l.onLine("discoverServices() returned " + ok);
                            if (!ok && !done[0]) {
                                done[0] = true;
                                h.removeCallbacks(timeout);
                                try { gatt.close(); } catch (Throwable ignored) { }
                                l.onDone(false, "discoverServices() returned false (status " + status + ")");
                            }
                        } catch (Throwable t) {
                            if (done[0]) return;
                            done[0] = true;
                            h.removeCallbacks(timeout);
                            try { gatt.close(); } catch (Throwable ignored) { }
                            l.onDone(false, "discoverServices threw " + AdapterInfo.err(t));
                        }
                    } });
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    if (done[0]) {
                        try { gatt.close(); } catch (Throwable ignored) { }
                        return;
                    }
                    done[0] = true;
                    h.removeCallbacks(timeout);
                    try { gatt.close(); } catch (Throwable ignored) { }
                    l.onDone(false, "GATT disconnected (status=" + status + ")");
                }
            }

            public void onServicesDiscovered(BluetoothGatt gatt, int status) {
                if (done[0]) return;
                done[0] = true;
                h.removeCallbacks(timeout);
                try {
                    l.onLine("onServicesDiscovered status=" + status);
                    List<BluetoothGattService> svcs = gatt.getServices();
                    int nChar = 0;
                    if (svcs == null || svcs.isEmpty()) {
                        l.onLine("No GATT services listed");
                    } else {
                        for (BluetoothGattService s : svcs) {
                            UUID u = s.getUuid();
                            l.onLine("  service " + u + " type=" + svcType(s.getType()));
                            List<BluetoothGattCharacteristic> cs = s.getCharacteristics();
                            if (cs == null) continue;
                            for (BluetoothGattCharacteristic c : cs) {
                                nChar++;
                                l.onLine("    char " + c.getUuid() + " props=" + props(c.getProperties()));
                            }
                        }
                    }
                    l.onDone(status == BluetoothGatt.GATT_SUCCESS,
                            "GATT services=" + (svcs == null ? 0 : svcs.size())
                                    + " characteristics=" + nChar + " status=" + status);
                } catch (Throwable t) {
                    l.onDone(false, "listing services failed: " + AdapterInfo.err(t));
                } finally {
                    try { gatt.disconnect(); } catch (Throwable ignored) { }
                    h.postDelayed(new Runnable() {
                        public void run() { try { gatt.close(); } catch (Throwable ignored) { } }
                    }, 400);
                }
            }
        };

        l.onLine("connectGatt(autoConnect=false) …");
        BluetoothGatt gatt;
        try {
            gatt = d.connectGatt(ctx, false, cb);
        } catch (Throwable t) {
            h.removeCallbacks(timeout);
            l.onDone(false, "connectGatt threw " + AdapterInfo.err(t));
            return;
        }
        if (gatt == null) {
            h.removeCallbacks(timeout);
            l.onDone(false, "connectGatt returned null");
            return;
        }
        gattHold[0] = gatt;
        l.onLine("connectGatt returned a BluetoothGatt instance");
        h.postDelayed(timeout, TIMEOUT_MS);
    }

    static String stateName(int s) {
        switch (s) {
            case BluetoothProfile.STATE_CONNECTED: return "CONNECTED";
            case BluetoothProfile.STATE_CONNECTING: return "CONNECTING";
            case BluetoothProfile.STATE_DISCONNECTED: return "DISCONNECTED";
            case BluetoothProfile.STATE_DISCONNECTING: return "DISCONNECTING";
            default: return "state " + s;
        }
    }

    static String svcType(int t) {
        return t == BluetoothGattService.SERVICE_TYPE_PRIMARY ? "primary" : t == BluetoothGattService.SERVICE_TYPE_SECONDARY ? "secondary" : "type " + t;
    }

    static String props(int p) {
        StringBuilder sb = new StringBuilder();
        if ((p & BluetoothGattCharacteristic.PROPERTY_READ) != 0) sb.append("read ");
        if ((p & BluetoothGattCharacteristic.PROPERTY_WRITE) != 0) sb.append("write ");
        if ((p & BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0) sb.append("write-nr ");
        if ((p & BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0) sb.append("notify ");
        if ((p & BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0) sb.append("indicate ");
        return sb.length() == 0 ? ("0x" + Integer.toHexString(p)) : sb.toString().trim();
    }
}
