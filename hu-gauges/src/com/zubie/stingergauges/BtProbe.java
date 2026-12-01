package com.zubie.stingergauges;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothClass;
import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Read-only Bluetooth probe (v0.3): can apps on this head unit use its Bluetooth radio for an OBDLink MX+ (classic SPP),
 * a Dragy (BLE) or BLE LED controllers (ELK-BLEDOM / BanlanX)?
 *
 * It reports adapter presence/state, the BLE feature flag and the bonded-device list, and on request runs one
 * 10 second scan (classic discovery, then BLE). It never enables or disables Bluetooth, never pairs, never connects,
 * never changes the device name or discoverability. Discovery is cancelled at the end. A classic scan can briefly
 * slow Bluetooth audio or a wireless CarPlay/Android Auto handshake, so it only runs when the user presses Scan
 * after the user confirms a warning.
 */
final class BtProbe {
    private BtProbe() { }

    static final int SCAN_MS = 10000;
    static volatile boolean scanning;
    static volatile String phase = "";
    static final Map<String, String> found = new LinkedHashMap<String, String>();
    static volatile String lastScan = "No scan yet.";
    static volatile boolean discStarted, discFinished;

    static BluetoothAdapter adapter() {
        try { return BluetoothAdapter.getDefaultAdapter(); } catch (Throwable t) { return null; }
    }

    static String state(int s) {
        switch (s) {
            case BluetoothAdapter.STATE_ON: return "ON";
            case BluetoothAdapter.STATE_OFF: return "OFF";
            case BluetoothAdapter.STATE_TURNING_ON: return "TURNING ON";
            case BluetoothAdapter.STATE_TURNING_OFF: return "TURNING OFF";
            default: return "state " + s;
        }
    }

    static boolean ble(Context c) {
        try { return c.getPackageManager().hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE); } catch (Throwable t) { return false; }
    }

    /** Status text: adapter, BLE flag, bonded devices. Pure reads. */
    static String status(Context c) {
        StringBuilder sb = new StringBuilder();
        BluetoothAdapter a = adapter();
        if (a == null) return "Bluetooth adapter: NOT AVAILABLE to apps (getDefaultAdapter() = null)\n";
        sb.append("Bluetooth adapter: present\n");
        try { sb.append("State: ").append(state(a.getState())).append(a.isEnabled() ? "" : "  (the app will not turn it on)").append('\n'); }
        catch (Throwable t) { sb.append("State: error ").append(t.getClass().getSimpleName()).append(" (").append(t.getMessage()).append(")\n"); }
        try { sb.append("Name: ").append(a.getName()).append('\n'); } catch (Throwable t) { sb.append("Name: blocked (").append(t.getClass().getSimpleName()).append(")\n"); }
        sb.append("BLE feature: ").append(ble(c) ? "yes" : "no").append(" · GATT service: ").append(gatt()).append('\n');
        try {
            Set<BluetoothDevice> b = a.getBondedDevices();
            sb.append("Paired devices: ").append(b == null ? 0 : b.size()).append('\n');
            if (b != null) for (BluetoothDevice d : b) sb.append("   ").append(describe(d, 0, false)).append('\n');
        } catch (Throwable t) { sb.append("Paired list: blocked (").append(t).append(")\n"); }
        return sb.toString();
    }

    static String describe(BluetoothDevice d, int rssi, boolean le) {
        String name = null;
        try { name = d.getName(); } catch (Throwable ignored) { }
        String type = "";
        try {
            int t = d.getType();
            type = t == BluetoothDevice.DEVICE_TYPE_CLASSIC ? "classic" : t == BluetoothDevice.DEVICE_TYPE_LE ? "BLE" : t == BluetoothDevice.DEVICE_TYPE_DUAL ? "dual" : "";
        } catch (Throwable ignored) { }
        if (type.length() == 0) type = le ? "BLE" : "classic";
        String cls = "";
        try { BluetoothClass bc = d.getBluetoothClass(); if (bc != null) cls = major(bc.getMajorDeviceClass()); } catch (Throwable ignored) { }
        return (name == null || name.length() == 0 ? "(no name)" : name) + "  " + d.getAddress() + "  " + type
                + (cls.length() > 0 ? " · " + cls : "") + (rssi != 0 ? "  " + rssi + " dBm" : "") + hint(name);
    }

    static String major(int m) {
        switch (m) {
            case BluetoothClass.Device.Major.PHONE: return "phone";
            case BluetoothClass.Device.Major.AUDIO_VIDEO: return "audio";
            case BluetoothClass.Device.Major.COMPUTER: return "computer";
            case BluetoothClass.Device.Major.UNCATEGORIZED: return "uncategorized";
            default: return "";
        }
    }

    /** Flags the devices Nathan cares about. */
    static String hint(String n) {
        if (n == null) return "";
        String s = n.toLowerCase(Locale.US);
        if (s.contains("obdlink") || s.contains("obdii") || s.contains("obd")) return "  ← OBD adapter";
        if (s.contains("dragy")) return "  ← Dragy";
        if (s.contains("elk-bledom") || s.contains("bledom") || s.contains("banlan") || s.contains("triones") || s.contains("qhm-")) return "  ← LED controller";
        return "";
    }

    /** One user-triggered scan: 10 s classic discovery, then up to 10 s BLE. Never pairs or connects. */
    static void scan(final Context ctx, final Runnable onUpdate) {
        final BluetoothAdapter a = adapter();
        if (a == null) { lastScan = "No adapter."; if (onUpdate != null) onUpdate.run(); return; }
        if (!a.isEnabled()) { lastScan = "Bluetooth is off. Turn it on in the car's settings; this app will not switch it on."; if (onUpdate != null) onUpdate.run(); return; }
        if (scanning) return;
        scanning = true;
        synchronized (found) { found.clear(); }
        final Handler h = new Handler(Looper.getMainLooper());
        final long t0 = System.currentTimeMillis();
        final BroadcastReceiver rx = new BroadcastReceiver() {
            public void onReceive(Context c, Intent i) {
                if (BluetoothAdapter.ACTION_DISCOVERY_STARTED.equals(i.getAction())) { discStarted = true; return; }
                if (BluetoothAdapter.ACTION_DISCOVERY_FINISHED.equals(i.getAction())) { discFinished = true; return; }
                if (!BluetoothDevice.ACTION_FOUND.equals(i.getAction())) return;
                BluetoothDevice d = i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
                if (d == null) return;
                int rssi = i.getShortExtra(BluetoothDevice.EXTRA_RSSI, (short) 0);
                synchronized (found) { found.put(d.getAddress(), describe(d, rssi, false)); }
                if (onUpdate != null) onUpdate.run();
            }
        };
        boolean classicOk;
        try {
            discStarted = discFinished = false;
            IntentFilter f = new IntentFilter(BluetoothDevice.ACTION_FOUND);
            f.addAction(BluetoothAdapter.ACTION_DISCOVERY_STARTED);
            f.addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED);
            ctx.registerReceiver(rx, f);
            classicOk = a.startDiscovery();
        } catch (Throwable t) { classicOk = false; phase = "classic scan blocked: " + t; }
        final boolean cOk = classicOk;
        phase = cOk ? "Classic scan…" : "Classic scan refused by the system";
        if (onUpdate != null) onUpdate.run();
        h.postDelayed(new Runnable() {
            public void run() {
                try { a.cancelDiscovery(); } catch (Throwable ignored) { }
                try { ctx.unregisterReceiver(rx); } catch (Throwable ignored) { }
                final int classicCount;
                synchronized (found) { classicCount = found.size(); }
                if (!ble(ctx)) { finish(cOk, classicCount, "BLE not supported (no FEATURE_BLUETOOTH_LE)", onUpdate, t0); return; }
                final BluetoothAdapter.LeScanCallback cb = new BluetoothAdapter.LeScanCallback() {
                    public void onLeScan(BluetoothDevice d, int rssi, byte[] rec) {
                        synchronized (found) { if (!found.containsKey(d.getAddress())) found.put(d.getAddress(), describe(d, rssi, true)); }
                        if (onUpdate != null) h.post(onUpdate);
                    }
                };
                // v0.4 asked for the BLE scan the instant classic discovery was cancelled and the stack refused it.
                // v0.5 waits 1.5 s for discovery to wind down, then tries up to 3 times, 1 s apart.
                final int[] tries = { 0 };
                h.postDelayed(new Runnable() {
                    public void run() {
                        tries[0]++;
                        boolean leOk;
                        String err = "";
                        try { leOk = a.startLeScan(cb); } catch (Throwable t) { leOk = false; err = " (" + t + ")"; }
                        if (!leOk && tries[0] < 3) { phase = "BLE scan refused, retry " + tries[0] + "/2…"; if (onUpdate != null) onUpdate.run(); h.postDelayed(this, 1000); return; }
                        final boolean lOk = leOk;
                        final String why = err;
                        phase = lOk ? "BLE scan…" : "BLE scan refused by the system";
                        if (onUpdate != null) onUpdate.run();
                        h.postDelayed(new Runnable() {
                            public void run() {
                                try { a.stopLeScan(cb); } catch (Throwable ignored) { }
                                int n; synchronized (found) { n = found.size(); }
                                finish(cOk, classicCount, lOk ? "BLE scan ran (try " + tries[0] + "), " + (n - classicCount) + " BLE-only devices"
                                        : "BLE scan refused " + tries[0] + " times (startLeScan=false" + why + "); GATT service: " + gatt(), onUpdate, t0);
                            }
                        }, lOk ? SCAN_MS : 0);
                    }
                }, 1500);
            }
        }, SCAN_MS);
    }

    private static void finish(boolean classicOk, int classic, String le, Runnable onUpdate, long t0) {
        scanning = false;
        phase = "";
        lastScan = new SimpleDateFormat("h:mm:ss a", Locale.US).format(new Date(t0)) + ": classic "
                + (classicOk ? "ran, " + classic + " devices (system said discovery " + (discStarted ? "started" : "never started") + (discFinished ? ", finished early" : "") + ")" : "refused") + "; " + le + ".";
        if (onUpdate != null) onUpdate.run();
    }

    /** Whether the system's BLE (GATT) service is running: one read through the Bluetooth manager, nothing sent over the air. */
    static String gatt() {
        try {
            BluetoothAdapter a = adapter();
            if (a == null) return "no adapter";
            java.lang.reflect.Field f = BluetoothAdapter.class.getDeclaredField("mManagerService");
            f.setAccessible(true);
            Object mgr = f.get(a);
            Object g = mgr.getClass().getMethod("getBluetoothGatt").invoke(mgr);
            return g == null ? "NOT running (BLE disabled in this head unit's Bluetooth stack)" : "running";
        } catch (Throwable t) { return "unknown (" + t.getClass().getSimpleName() + ")"; }
    }

    static String verdict(Context c) {
        BluetoothAdapter a = adapter();
        if (a == null) return "Apps cannot reach the Bluetooth radio: MX+, Dragy and LED control would not work from this app.";
        boolean le = ble(c) && !gatt().startsWith("NOT");
        StringBuilder s = new StringBuilder("Apps can reach the Bluetooth adapter. ");
        s.append("Classic SPP (OBDLink MX+) is likely possible");
        s.append(le ? "; BLE works, so Dragy and BLE LED controllers are likely possible too." : "; BLE is switched off in this head unit's Bluetooth stack (no GATT service), so Dragy and BLE LED controllers can't be reached from apps.");
        s.append(" Run a scan to confirm (press the OBDLink MX+ pairing button first so it is discoverable).");
        return s.toString();
    }

    static String report(Context c) {
        StringBuilder sb = new StringBuilder("== Bluetooth ==\n").append(status(c)).append("Last scan: ").append(lastScan).append('\n');
        synchronized (found) { for (String v : found.values()) sb.append("   ").append(v).append('\n'); }
        sb.append(verdict(c)).append('\n');
        return sb.toString();
    }
}
