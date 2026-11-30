package com.nathan.btscanner;

import android.bluetooth.BluetoothClass;
import android.bluetooth.BluetoothDevice;

import java.util.Locale;

/** Labels for BluetoothDevice name, type, class and bond state. */
final class Devices {
    private Devices() { }

    static String name(BluetoothDevice d) {
        try {
            String n = d.getName();
            if (n != null && n.length() > 0) return n;
        } catch (Throwable ignored) { }
        return "(no name)";
    }

    static String address(BluetoothDevice d) {
        try { return d.getAddress(); } catch (Throwable t) { return "?"; }
    }

    static int bondState(BluetoothDevice d) {
        try { return d.getBondState(); } catch (Throwable t) { return BluetoothDevice.BOND_NONE; }
    }

    static boolean isBonded(BluetoothDevice d) {
        return bondState(d) == BluetoothDevice.BOND_BONDED;
    }

    static boolean isLeOnly(BluetoothDevice d) {
        try { return d.getType() == BluetoothDevice.DEVICE_TYPE_LE; } catch (Throwable t) { return false; }
    }

    static String bondName(BluetoothDevice d) { return bondName(bondState(d)); }

    static String bondName(int s) {
        if (s == BluetoothDevice.BOND_BONDED) return "bonded";
        if (s == BluetoothDevice.BOND_BONDING) return "bonding";
        if (s == BluetoothDevice.BOND_NONE) return "unbonded";
        if (s == BluetoothDevice.ERROR) return "error";
        return "bond " + s;
    }

    static String typeName(BluetoothDevice d, boolean leHint) {
        try {
            int t = d.getType();
            if (t == BluetoothDevice.DEVICE_TYPE_CLASSIC) return "classic";
            if (t == BluetoothDevice.DEVICE_TYPE_LE) return "LE";
            if (t == BluetoothDevice.DEVICE_TYPE_DUAL) return "dual";
            if (t == BluetoothDevice.DEVICE_TYPE_UNKNOWN) return leHint ? "LE?" : "unknown";
        } catch (Throwable ignored) { }
        return leHint ? "LE" : "classic";
    }

    static String className(BluetoothDevice d) {
        try {
            BluetoothClass bc = d.getBluetoothClass();
            if (bc == null) return "";
            String major = major(bc.getMajorDeviceClass());
            int dev = bc.getDeviceClass();
            String extra = device(dev);
            if (major.length() == 0 && extra.length() == 0) return "class 0x" + Integer.toHexString(dev);
            if (extra.length() > 0 && !extra.equals(major)) return major + "/" + extra;
            return major;
        } catch (Throwable t) {
            return "";
        }
    }

    static String major(int m) {
        switch (m) {
            case BluetoothClass.Device.Major.MISC: return "misc";
            case BluetoothClass.Device.Major.COMPUTER: return "computer";
            case BluetoothClass.Device.Major.PHONE: return "phone";
            case BluetoothClass.Device.Major.NETWORKING: return "network";
            case BluetoothClass.Device.Major.AUDIO_VIDEO: return "audio";
            case BluetoothClass.Device.Major.PERIPHERAL: return "peripheral";
            case BluetoothClass.Device.Major.IMAGING: return "imaging";
            case BluetoothClass.Device.Major.WEARABLE: return "wearable";
            case BluetoothClass.Device.Major.TOY: return "toy";
            case BluetoothClass.Device.Major.HEALTH: return "health";
            case BluetoothClass.Device.Major.UNCATEGORIZED: return "uncategorized";
            default: return "";
        }
    }

    static String device(int c) {
        switch (c) {
            case BluetoothClass.Device.AUDIO_VIDEO_HEADPHONES: return "headphones";
            case BluetoothClass.Device.AUDIO_VIDEO_HANDSFREE: return "handsfree";
            case BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO: return "car audio";
            case BluetoothClass.Device.AUDIO_VIDEO_LOUDSPEAKER: return "speaker";
            case BluetoothClass.Device.AUDIO_VIDEO_WEARABLE_HEADSET: return "headset";
            case BluetoothClass.Device.PHONE_SMART: return "smartphone";
            case BluetoothClass.Device.PHONE_CELLULAR: return "cellular";
            case BluetoothClass.Device.COMPUTER_LAPTOP: return "laptop";
            case BluetoothClass.Device.COMPUTER_DESKTOP: return "desktop";
            case BluetoothClass.Device.PERIPHERAL_POINTING: return "mouse";
            case BluetoothClass.Device.PERIPHERAL_KEYBOARD: return "keyboard";
            default: return "";
        }
    }

    static String hint(String n) {
        if (n == null) return "";
        String s = n.toLowerCase(Locale.US);
        if (s.contains("obdlink") || s.contains("obdii") || s.contains("obd-") || s.equals("obdii") || s.contains("elm327") || s.contains("vgate"))
            return "  ← OBD adapter";
        if (s.contains("dragy")) return "  ← Dragy";
        if (s.contains("jb4") || s.contains("connect kit") || (s.contains("bmw") && s.contains("jb"))) return "  ← JB4 kit";
        return "";
    }

    static String describe(BluetoothDevice d) {
        return name(d) + "  " + address(d) + "  " + typeName(d, false) + "  ·  " + bondName(d);
    }

    static String line(BluetoothDevice d, int rssi, boolean leHint) {
        String cls = className(d);
        String n = name(d);
        return n + "  " + address(d) + "  " + typeName(d, leHint)
                + (cls.length() > 0 ? "  ·  " + cls : "")
                + "  ·  " + bondName(d)
                + (rssi != 0 ? "  " + rssi + " dBm" : "")
                + hint(n);
    }
}
