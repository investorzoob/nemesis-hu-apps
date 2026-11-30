package com.nathan.btscanner;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Parcelable;

import java.lang.reflect.Method;

/**
 * Head-unit-initiated pairing for classic devices (OBDLink MX+ has no screen,
 * and the car Bluetooth menu only pairs when the other device starts it).
 * Registers for PAIRING_REQUEST / BOND_STATE_CHANGED and answers with setPin
 * plus setPairingConfirmation, including reflection fallbacks on API 19.
 */
final class Pairing {
    static final String DEFAULT_PIN = "1234";
    static final String ACTION_PAIRING_CANCEL = "android.bluetooth.device.action.PAIRING_CANCEL";
    private static final int BOND_TIMEOUT_MS = 30000;
    private static final int PRE_BOND_WAIT_MS = 1500;

    interface Listener {
        void onLine(String line);
        void onBonded(BluetoothDevice device, boolean initiatedHere);
        void onBondFailed(BluetoothDevice device, String reason);
        void onBondChanged();
        void onPasskey(BluetoothDevice device, int key, String variant);
    }

    private final Context ctx;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable bondTimeout = new Runnable() {
        public void run() { onBondTimeout(); }
    };
    private BroadcastReceiver rx;
    private Listener listener;
    private String pin = DEFAULT_PIN;
    private String pendingAddr;

    Pairing(Context ctx) { this.ctx = ctx.getApplicationContext(); }

    void setListener(Listener l) { this.listener = l; }

    void setPin(String p) {
        if (p == null) { pin = DEFAULT_PIN; return; }
        String t = p.trim();
        pin = t.length() == 0 ? DEFAULT_PIN : t;
    }

    String pin() { return pin; }

    void start() {
        if (rx != null) return;
        rx = new BroadcastReceiver() {
            public void onReceive(Context c, Intent i) { handle(i, this); }
        };
        IntentFilter f = new IntentFilter();
        f.addAction(BluetoothDevice.ACTION_PAIRING_REQUEST);
        f.addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED);
        f.addAction(BluetoothDevice.ACTION_ACL_CONNECTED);
        f.addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED);
        f.addAction(BluetoothDevice.ACTION_ACL_DISCONNECT_REQUESTED);
        f.addAction(BluetoothDevice.ACTION_UUID);
        f.addAction(ACTION_PAIRING_CANCEL);
        f.addAction(BluetoothAdapter.ACTION_CONNECTION_STATE_CHANGED);
        try { f.setPriority(IntentFilter.SYSTEM_HIGH_PRIORITY); } catch (Throwable ignored) {
            try { f.setPriority(1000); } catch (Throwable ignored2) { }
        }
        ctx.registerReceiver(rx, f);
        line("Pairing receiver registered (default PIN " + DEFAULT_PIN + ")");
        line("IBluetooth TRANSACTION fields: " + RootBt.stubTransactions());
    }

    void stop() {
        h.removeCallbacksAndMessages(null);
        try { if (rx != null) ctx.unregisterReceiver(rx); } catch (Throwable ignored) { }
        rx = null;
        pendingAddr = null;
    }

    void pair(final BluetoothDevice d) {
        if (d == null) { line("Pair failed: no device"); return; }
        pendingAddr = Devices.address(d);
        line("=== Pair  " + Devices.describe(d) + "  PIN=" + pin + " ===");
        BluetoothAdapter a = AdapterInfo.adapter(ctx);
        try {
            if (a != null) a.cancelDiscovery();
        } catch (Throwable t) {
            line("cancelDiscovery before pair: " + AdapterInfo.err(t));
        }
        line("bond state before createBond: " + Devices.bondName(d)
                + "  — waiting " + PRE_BOND_WAIT_MS + " ms after cancelDiscovery…");
        h.removeCallbacks(bondTimeout);
        h.postDelayed(new Runnable() {
            public void run() { startBond(d); }
        }, PRE_BOND_WAIT_MS);
    }

    private void startBond(BluetoothDevice d) {
        boolean ok = false;
        String how = "createBond()";
        try {
            ok = d.createBond();
        } catch (Throwable t) {
            line("createBond() threw: " + AdapterInfo.err(t) + " — trying reflection");
            Object r = invoke(d, "createBond", new Class[] {}, new Object[] {});
            if (Boolean.TRUE.equals(r)) { ok = true; how = "reflection createBond()"; }
            else if (r instanceof Throwable) line("reflection createBond failed: " + AdapterInfo.err((Throwable) r));
        }
        line(how + " returned " + ok);
        if (ok) {
            h.removeCallbacks(bondTimeout);
            h.postDelayed(bondTimeout, BOND_TIMEOUT_MS);
            return;
        }
        int st = Devices.bondState(d);
        if (st == BluetoothDevice.BOND_BONDED) {
            line("already bonded (createBond returned false)");
            pendingAddr = null;
            if (listener != null) listener.onBonded(d, true);
            return;
        }
        if (st == BluetoothDevice.BOND_BONDING) {
            line("bonding already in progress — waiting for BOND_STATE_CHANGED");
            h.removeCallbacks(bondTimeout);
            h.postDelayed(bondTimeout, BOND_TIMEOUT_MS);
            return;
        }
        pendingAddr = null;
        if (listener != null) listener.onBondFailed(d, "createBond returned false, state=" + Devices.bondName(st));
    }

    private void onBondTimeout() {
        if (pendingAddr == null) return;
        BluetoothDevice d = null;
        try {
            BluetoothAdapter a = AdapterInfo.adapter(ctx);
            if (a != null) d = a.getRemoteDevice(pendingAddr);
        } catch (Throwable ignored) { }
        int st = d == null ? -1 : Devices.bondState(d);
        if (st == BluetoothDevice.BOND_BONDED) return;
        String why = "pairing timed out after " + (BOND_TIMEOUT_MS / 1000) + "s, state=" + Devices.bondName(st);
        line("Pairing timeout for " + pendingAddr + "  " + why);
        BluetoothDevice failed = d;
        String addr = pendingAddr;
        pendingAddr = null;
        if (listener != null && failed != null) listener.onBondFailed(failed, why);
        else if (listener != null) listener.onBondFailed(null, why + "  " + addr);
    }

    private void handle(Intent i, BroadcastReceiver self) {
        String act = i.getAction();
        if (act == null) return;
        BluetoothDevice d = null;
        try { d = i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE); } catch (Throwable ignored) { }
        String dev = d == null ? "(no device extra)" : Devices.describe(d);

        if (BluetoothDevice.ACTION_PAIRING_REQUEST.equals(act)) {
            handlePairingRequest(i, d, self);
            return;
        }
        if (BluetoothDevice.ACTION_BOND_STATE_CHANGED.equals(act)) {
            int st = i.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.ERROR);
            int prev = i.getIntExtra(BluetoothDevice.EXTRA_PREVIOUS_BOND_STATE, BluetoothDevice.ERROR);
            int reason = -1;
            try { reason = i.getIntExtra("android.bluetooth.device.extra.REASON", -1); } catch (Throwable ignored) { }
            line("BOND_STATE_CHANGED  " + dev
                    + "  " + Devices.bondName(prev) + " → " + Devices.bondName(st)
                    + (reason >= 0 ? "  reason=" + unbondReason(reason) : "")
                    + "  extras=" + extras(i));
            if (listener != null) listener.onBondChanged();
            String addr = d == null ? null : Devices.address(d);
            boolean ours = pendingAddr != null && addr != null && pendingAddr.equalsIgnoreCase(addr);
            if (st == BluetoothDevice.BOND_BONDED) {
                h.removeCallbacks(bondTimeout);
                if (ours) pendingAddr = null;
                if (listener != null && d != null) listener.onBonded(d, ours || prev == BluetoothDevice.BOND_BONDING);
            } else if (st == BluetoothDevice.BOND_NONE && prev == BluetoothDevice.BOND_BONDING) {
                h.removeCallbacks(bondTimeout);
                String why = "bond failed (bonding → unbonded"
                        + (reason >= 0 ? ", " + unbondReason(reason) : "") + ")";
                if (ours) pendingAddr = null;
                if (listener != null && d != null) listener.onBondFailed(d, why);
            }
            return;
        }
        if (ACTION_PAIRING_CANCEL.equals(act)) {
            line("PAIRING_CANCEL  " + dev + "  extras=" + extras(i));
            return;
        }
        if (BluetoothDevice.ACTION_ACL_CONNECTED.equals(act)) {
            line("ACL_CONNECTED  " + dev);
            return;
        }
        if (BluetoothDevice.ACTION_ACL_DISCONNECTED.equals(act)) {
            line("ACL_DISCONNECTED  " + dev);
            return;
        }
        if (BluetoothDevice.ACTION_ACL_DISCONNECT_REQUESTED.equals(act)) {
            line("ACL_DISCONNECT_REQUESTED  " + dev);
            return;
        }
        if (BluetoothDevice.ACTION_UUID.equals(act)) {
            line("ACTION_UUID  " + dev + "  " + uuids(i));
            return;
        }
        if (BluetoothAdapter.ACTION_CONNECTION_STATE_CHANGED.equals(act)) {
            int st = i.getIntExtra(BluetoothAdapter.EXTRA_CONNECTION_STATE, -1);
            int prev = i.getIntExtra(BluetoothAdapter.EXTRA_PREVIOUS_CONNECTION_STATE, -1);
            line("CONNECTION_STATE_CHANGED  " + dev + "  " + connName(prev) + " → " + connName(st));
            return;
        }
        line(act + "  " + dev + "  extras=" + extras(i));
    }

    private void handlePairingRequest(Intent i, BluetoothDevice d, BroadcastReceiver self) {
        int variant = extraInt(i, "android.bluetooth.device.extra.PAIRING_VARIANT", -1);
        try {
            int v = i.getIntExtra(BluetoothDevice.EXTRA_PAIRING_VARIANT, -1);
            if (v != -1) variant = v;
        } catch (Throwable ignored) { }
        int key = extraInt(i, "android.bluetooth.device.extra.PAIRING_KEY", -1);
        try {
            int k = i.getIntExtra(BluetoothDevice.EXTRA_PAIRING_KEY, -1);
            if (k != -1) key = k;
        } catch (Throwable ignored) { }
        line("PAIRING_REQUEST  " + (d == null ? "(no device)" : Devices.describe(d))
                + "  variant=" + variantName(variant) + " (" + variant + ")"
                + (key >= 0 ? "  key=" + key : "")
                + "  will use PIN=" + pin
                + "  extras=" + extras(i));
        if (d == null) {
            line("PAIRING_REQUEST has no device; cannot setPin");
            return;
        }
        if (isConfirmVariant(variant) || variant < 0) {
            if (listener != null) listener.onPasskey(d, key, variantName(variant));
        }

        boolean handled = false;
        String how;
        if (isPinVariant(variant)) {
            handled = callSetPin(d);
            how = "setPin(\"" + pin + "\")=" + handled;
            if (!handled) {
                boolean conf = confirmWithFallback(d, key);
                how += ", confirmWithFallback=" + conf;
                handled = conf;
            }
        } else if (isPasskeyEntry(variant)) {
            handled = callSetPasskeyValue(d, key >= 0 ? key : -1);
            how = "setPasskey(" + (key >= 0 ? key : pin) + ")=" + handled;
            if (!handled) {
                handled = callSetPin(d);
                how += ", setPin=" + handled;
            }
        } else if (isConfirmVariant(variant) || variant < 0) {
            handled = confirmWithFallback(d, key);
            how = "confirmWithFallback=" + handled;
        } else {
            boolean c = confirmWithFallback(d, key);
            boolean p = callSetPin(d);
            handled = c || p;
            how = "unknown variant: confirmWithFallback=" + c + " setPin=" + p;
        }
        line("PAIRING_REQUEST handled=" + handled + "  " + how);
        if (handled) {
            try {
                self.abortBroadcast();
                line("abortBroadcast() on PAIRING_REQUEST (to skip system pairing UI)");
            } catch (Throwable t) {
                line("abortBroadcast failed: " + AdapterInfo.err(t));
            }
        }
    }

    /** setPairingConfirmation(true), then privileged IBluetooth / su / app_process fallbacks. */
    private boolean confirmWithFallback(final BluetoothDevice d, final int key) {
        line("confirming passkey" + (key >= 0 ? " " + formatPasskey(key) : "")
                + "  uid=" + android.os.Process.myUid()
                + "  BLUETOOTH_PRIVILEGED=" + Privilege.perm(ctx, "android.permission.BLUETOOTH_PRIVILEGED"));
        boolean ok = callSetConfirmation(d, true);
        if (ok) return true;
        if (key >= 0) {
            boolean pk = callSetPasskeyValue(d, key);
            line("setPasskey(" + formatPasskey(key) + ") as extra confirm attempt=" + pk);
            if (pk) return true;
        }
        line("setPairingConfirmation returned false — trying in-process IBluetooth, then root/shell in the background");
        RootBt.Log log = new RootBt.Log() {
            public void line(String s) { Pairing.this.line(s); }
        };
        boolean priv = RootBt.confirmInProcess(d, true, log);
        line("in-process IBluetooth confirm returned " + priv);
        if (priv) return true;
        final BluetoothDevice dev = d;
        final int passkey = key;
        new Thread(new Runnable() {
            public void run() {
                RootBt.Log bg = new RootBt.Log() {
                    public void line(String s) { Pairing.this.line(s); }
                };
                boolean shell = RootBt.confirmViaShell(ctx, dev, true, passkey, bg);
                line("root/shell confirm returned " + shell);
            }
        }, "root-confirm").start();
        return false;
    }

    static String formatPasskey(int key) {
        if (key < 0) return "?";
        String s = String.valueOf(key);
        while (s.length() < 6) s = "0" + s;
        return s;
    }

    static String unbondReason(int r) {
        String name;
        switch (r) {
            case 0: name = "NONE"; break;
            case 1: name = "AUTH_FAILED"; break;
            case 2: name = "AUTH_REJECTED"; break;
            case 3: name = "AUTH_CANCELED"; break;
            case 4: name = "REMOTE_DEVICE_DOWN"; break;
            case 5: name = "DISCOVERY_IN_PROGRESS"; break;
            case 6: name = "AUTH_TIMEOUT"; break;
            case 7: name = "REPEATED_ATTEMPTS"; break;
            case 8: name = "REMOTE_AUTH_CANCELED"; break;
            case 9: name = "REMOVED"; break;
            default: name = "unknown"; break;
        }
        return r + " (" + name + ")";
    }

    private boolean isPinVariant(int v) {
        return v == variantField("PAIRING_VARIANT_PIN", 0)
                || v == variantField("PAIRING_VARIANT_DISPLAY_PIN", 5);
    }

    private boolean isPasskeyEntry(int v) {
        return v == variantField("PAIRING_VARIANT_PASSKEY", 1);
    }

    private boolean isConfirmVariant(int v) {
        return v == variantField("PAIRING_VARIANT_PASSKEY_CONFIRMATION", 2)
                || v == variantField("PAIRING_VARIANT_CONSENT", 3)
                || v == variantField("PAIRING_VARIANT_DISPLAY_PASSKEY", 4)
                || v == variantField("PAIRING_VARIANT_OOB_CONSENT", 6);
    }

    private static int variantField(String field, int fallback) {
        try { return BluetoothDevice.class.getField(field).getInt(null); }
        catch (Throwable t) { return fallback; }
    }

    private static String variantName(int v) {
        if (v == 0) return "PIN";
        if (v == 1) return "PASSKEY";
        if (v == 2) return "PASSKEY_CONFIRMATION";
        if (v == 3) return "CONSENT";
        if (v == 4) return "DISPLAY_PASSKEY";
        if (v == 5) return "DISPLAY_PIN";
        if (v == 6) return "OOB_CONSENT";
        if (v < 0) return "missing";
        return "unknown";
    }

    private boolean callSetPin(BluetoothDevice d) {
        byte[] bytes = pinBytes();
        try {
            boolean r = d.setPin(bytes);
            line("setPin(byte[]) API returned " + r);
            if (r) return true;
        } catch (Throwable t) {
            line("setPin(byte[]) API failed: " + AdapterInfo.err(t));
        }
        Object r = invoke(d, "setPin", new Class[] { byte[].class }, new Object[] { bytes });
        if (Boolean.TRUE.equals(r)) { line("reflection setPin(byte[]) returned true"); return true; }
        if (r instanceof Throwable) line("reflection setPin(byte[]) failed: " + AdapterInfo.err((Throwable) r));
        else line("reflection setPin(byte[]) returned " + r);
        byte[] conv = convertPinToBytes(pin);
        if (conv != null && conv != bytes) {
            try {
                if (d.setPin(conv)) { line("setPin(convertPinToBytes) returned true"); return true; }
            } catch (Throwable t) {
                line("setPin(convertPinToBytes) failed: " + AdapterInfo.err(t));
            }
            Object r2 = invoke(d, "setPin", new Class[] { byte[].class }, new Object[] { conv });
            if (Boolean.TRUE.equals(r2)) { line("reflection setPin(convertPinToBytes) returned true"); return true; }
        }
        return false;
    }

    private boolean callSetPasskey(BluetoothDevice d) {
        int key;
        try { key = Integer.parseInt(pin); }
        catch (Throwable t) {
            line("PIN is not numeric; setPasskey skipped");
            return false;
        }
        return callSetPasskeyValue(d, key);
    }

    private boolean callSetPasskeyValue(BluetoothDevice d, int key) {
        if (key < 0) {
            try { key = Integer.parseInt(pin); }
            catch (Throwable t) { return false; }
        }
        Object r = invoke(d, "setPasskey", new Class[] { int.class }, new Object[] { Integer.valueOf(key) });
        if (Boolean.TRUE.equals(r)) { line("reflection setPasskey(" + formatPasskey(key) + ") returned true"); return true; }
        if (r instanceof Throwable) line("reflection setPasskey(" + formatPasskey(key) + ") failed: " + AdapterInfo.err((Throwable) r));
        else line("reflection setPasskey(" + formatPasskey(key) + ") returned " + r);
        return false;
    }

    private boolean callSetConfirmation(BluetoothDevice d, boolean confirm) {
        try {
            boolean r = d.setPairingConfirmation(confirm);
            line("setPairingConfirmation(" + confirm + ") API returned " + r);
            if (r) return true;
        } catch (Throwable t) {
            line("setPairingConfirmation API failed: " + AdapterInfo.err(t));
        }
        Object r = invoke(d, "setPairingConfirmation", new Class[] { boolean.class },
                new Object[] { Boolean.valueOf(confirm) });
        if (Boolean.TRUE.equals(r)) { line("reflection setPairingConfirmation returned true"); return true; }
        if (r instanceof Throwable) line("reflection setPairingConfirmation failed: " + AdapterInfo.err((Throwable) r));
        else line("reflection setPairingConfirmation returned " + r);
        return false;
    }

    private byte[] pinBytes() {
        byte[] conv = convertPinToBytes(pin);
        if (conv != null) return conv;
        try { return pin.getBytes("UTF-8"); } catch (Throwable t) { return pin.getBytes(); }
    }

    private static byte[] convertPinToBytes(String pin) {
        try {
            Method m = BluetoothDevice.class.getMethod("convertPinToBytes", String.class);
            Object r = m.invoke(null, pin);
            if (r instanceof byte[]) return (byte[]) r;
        } catch (Throwable ignored) { }
        return null;
    }

    private static Object invoke(Object target, String name, Class<?>[] types, Object[] args) {
        try {
            Method m = target.getClass().getMethod(name, types);
            m.setAccessible(true);
            return m.invoke(target, args);
        } catch (Throwable t) {
            try {
                Method m = target.getClass().getDeclaredMethod(name, types);
                m.setAccessible(true);
                return m.invoke(target, args);
            } catch (Throwable t2) {
                return t2;
            }
        }
    }

    private static int extraInt(Intent i, String key, int def) {
        try { return i.getIntExtra(key, def); } catch (Throwable t) { return def; }
    }

    private static String connName(int s) {
        if (s == BluetoothAdapter.STATE_CONNECTED) return "CONNECTED";
        if (s == BluetoothAdapter.STATE_CONNECTING) return "CONNECTING";
        if (s == BluetoothAdapter.STATE_DISCONNECTED) return "DISCONNECTED";
        if (s == BluetoothAdapter.STATE_DISCONNECTING) return "DISCONNECTING";
        return "state " + s;
    }

    private static String extras(Intent i) {
        try {
            Bundle b = i.getExtras();
            if (b == null) return "{}";
            StringBuilder sb = new StringBuilder("{");
            boolean first = true;
            for (String k : b.keySet()) {
                if (!first) sb.append(", ");
                first = false;
                Object v = null;
                try { v = b.get(k); } catch (Throwable ignored) { }
                sb.append(k).append("=").append(String.valueOf(v));
            }
            return sb.append("}").toString();
        } catch (Throwable t) {
            return "(extras unreadable)";
        }
    }

    private static String uuids(Intent i) {
        try {
            Parcelable[] arr = i.getParcelableArrayExtra(BluetoothDevice.EXTRA_UUID);
            if (arr == null || arr.length == 0) return "no UUIDs";
            StringBuilder sb = new StringBuilder();
            for (int n = 0; n < arr.length; n++) {
                if (n > 0) sb.append(", ");
                sb.append(String.valueOf(arr[n]));
            }
            return sb.toString();
        } catch (Throwable t) {
            return "UUIDs unreadable: " + AdapterInfo.err(t);
        }
    }

    private void line(String s) {
        if (listener != null) listener.onLine(s);
    }
}
