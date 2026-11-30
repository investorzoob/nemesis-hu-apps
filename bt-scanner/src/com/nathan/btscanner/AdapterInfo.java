package com.nathan.btscanner;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;

import java.util.Set;

/** Read-only report of the Bluetooth adapter, feature flags and build props. */
final class AdapterInfo {
    private AdapterInfo() { }

    static BluetoothAdapter adapter(Context ctx) {
        try {
            if (Build.VERSION.SDK_INT >= 18) {
                BluetoothManager bm = (BluetoothManager) ctx.getSystemService(Context.BLUETOOTH_SERVICE);
                if (bm != null) {
                    BluetoothAdapter a = bm.getAdapter();
                    if (a != null) return a;
                }
            }
        } catch (Throwable ignored) { }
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

    static String report(Context ctx) {
        StringBuilder sb = new StringBuilder();
        PackageManager pm = ctx.getPackageManager();
        boolean featBt, featLe;
        try { featBt = pm.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH); } catch (Throwable t) { featBt = false; }
        try { featLe = pm.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE); } catch (Throwable t) { featLe = false; }

        BluetoothAdapter a = adapter(ctx);
        if (a == null) {
            sb.append("Adapter: NOT AVAILABLE to apps\n");
            sb.append("(getDefaultAdapter / BluetoothManager = null)\n");
        } else {
            sb.append("Adapter: present\n");
            try {
                sb.append("Enabled: ").append(a.isEnabled() ? "yes" : "no")
                        .append("  (").append(state(a.getState())).append(")\n");
            } catch (Throwable t) {
                sb.append("Enabled: error ").append(err(t)).append('\n');
            }
            try { sb.append("Name: ").append(a.getName()).append('\n'); }
            catch (Throwable t) { sb.append("Name: blocked (").append(err(t)).append(")\n"); }
            try {
                String addr = a.getAddress();
                sb.append("Address: ").append(addr == null ? "(null)" : addr).append('\n');
            } catch (Throwable t) { sb.append("Address: blocked (").append(err(t)).append(")\n"); }
        }
        sb.append("Features: bluetooth=").append(yn(featBt))
                .append("  bluetooth_le=").append(yn(featLe)).append('\n');
        sb.append("Multiple advertisement: ").append(multiAdv()).append('\n');
        sb.append("GATT service: ").append(gattStatus(a)).append('\n');
        if (a != null) {
            sb.append("Offloaded filtering: ").append(api21Bool(a, "isOffloadedFilteringSupported")).append('\n');
            sb.append("Offloaded scan batching: ").append(api21Bool(a, "isOffloadedScanBatchingSupported")).append('\n');
        }
        try {
            Class.forName("android.bluetooth.le.BluetoothLeScanner");
            sb.append("BluetoothLeScanner class: present\n");
        } catch (Throwable t) {
            sb.append("BluetoothLeScanner class: NOT present\n");
        }
        if (a != null) {
            try {
                java.util.Set<BluetoothDevice> bonded = a.getBondedDevices();
                sb.append("Paired (bonded) devices: ").append(bonded == null ? 0 : bonded.size()).append('\n');
                if (bonded != null) {
                    for (BluetoothDevice d : bonded) {
                        sb.append("  - ").append(Devices.describe(d));
                        String cls = Devices.className(d);
                        if (cls.length() > 0) sb.append("  ·  ").append(cls);
                        sb.append(Devices.hint(Devices.name(d))).append('\n');
                    }
                }
            } catch (Throwable t) {
                sb.append("Paired list: blocked (").append(err(t)).append(")\n");
            }
        }
        sb.append("API ").append(Build.VERSION.SDK_INT)
                .append("  (Android ").append(Build.VERSION.RELEASE).append(")\n");
        sb.append("Model: ").append(safe(Build.MODEL))
                .append("  /  ").append(safe(Build.MANUFACTURER)).append(" ").append(safe(Build.DEVICE)).append('\n');
        sb.append("Product: ").append(safe(Build.PRODUCT))
                .append("  Board: ").append(safe(Build.BOARD)).append('\n');
        sb.append("Build: ").append(safe(Build.DISPLAY)).append('\n');
        sb.append("Incremental: ").append(safe(Build.VERSION.INCREMENTAL)).append('\n');
        sb.append("Fingerprint: ").append(safe(Build.FINGERPRINT)).append('\n');
        return sb.toString();
    }

    static String yn(boolean v) { return v ? "yes" : "no"; }

    static String err(Throwable t) {
        String m = t.getMessage();
        return t.getClass().getSimpleName() + (m == null || m.length() == 0 ? "" : ": " + m);
    }

    static String safe(String s) { return s == null ? "?" : s; }

    static String multiAdv() {
        if (Build.VERSION.SDK_INT < 21) return "n/a (API 21+)";
        try {
            BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
            if (a == null) return "no adapter";
            Object r = a.getClass().getMethod("isMultipleAdvertisementSupported").invoke(a);
            return Boolean.TRUE.equals(r) ? "yes" : "no";
        } catch (Throwable t) {
            return "error (" + err(t) + ")";
        }
    }

    static String api21Bool(BluetoothAdapter a, String method) {
        if (Build.VERSION.SDK_INT < 21) return "n/a (API 21+)";
        try {
            Object r = a.getClass().getMethod(method).invoke(a);
            return Boolean.TRUE.equals(r) ? "yes" : "no";
        } catch (Throwable t) {
            return "error (" + err(t) + ")";
        }
    }

    /** Whether the system's BLE (GATT) service is running: reflection read, nothing sent over the air. */
    static String gattStatus(BluetoothAdapter a) {
        if (a == null) return "no adapter";
        try {
            java.lang.reflect.Field f = BluetoothAdapter.class.getDeclaredField("mManagerService");
            f.setAccessible(true);
            Object mgr = f.get(a);
            if (mgr == null) return "manager service is null";
            Object g = mgr.getClass().getMethod("getBluetoothGatt").invoke(mgr);
            return g == null ? "NOT running (BLE disabled in this unit's Bluetooth stack)" : "running";
        } catch (Throwable t) {
            return "unknown (" + t.getClass().getSimpleName() + ")";
        }
    }
}
