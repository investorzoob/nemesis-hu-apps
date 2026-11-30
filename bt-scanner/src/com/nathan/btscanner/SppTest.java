package com.nathan.btscanner;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.content.Context;

import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Method;
import java.util.UUID;

/**
 * RFCOMM / SPP connect test for OBDLink MX+ and ELM327-style adapters.
 * Tries secure, then insecure, then reflection createRfcommSocket(channel 1).
 * If connected, sends ATZ, ATI and ATRV and returns the replies.
 */
final class SppTest {
    static final UUID SPP = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");

    interface Listener {
        void onLine(String line);
        void onDone(boolean ok, String summary);
    }

    static void run(final Context ctx, final String address, final Listener l) {
        new Thread(new Runnable() {
            public void run() { runSync(ctx, address, l); }
        }, "spp-test").start();
    }

    private static void runSync(Context ctx, String address, Listener l) {
        BluetoothAdapter a = AdapterInfo.adapter(ctx);
        if (a == null) { l.onDone(false, "no adapter"); return; }
        try { a.cancelDiscovery(); } catch (Throwable ignored) { }

        BluetoothDevice d;
        try { d = a.getRemoteDevice(address); }
        catch (Throwable t) { l.onDone(false, "getRemoteDevice failed: " + AdapterInfo.err(t)); return; }
        l.onLine("device " + Devices.describe(d) + "  — waiting 1.5s after cancelDiscovery before connect");
        sleep(1500);

        String[] names = { "secure createRfcommSocketToServiceRecord",
                "insecure createInsecureRfcommSocketToServiceRecord",
                "reflection createRfcommSocket(channel 1)" };

        BluetoothSocket sock = null;
        String used = null;
        StringBuilder attempts = new StringBuilder();
        for (int i = 0; i < 3; i++) {
            if (i > 0) {
                l.onLine("waiting 2s before next SPP method…");
                sleep(2000);
            }
            l.onLine("SPP try " + (i + 1) + "/3: " + names[i] + " …");
            BluetoothSocket s = null;
            try {
                if (i == 0) s = d.createRfcommSocketToServiceRecord(SPP);
                else if (i == 1) s = d.createInsecureRfcommSocketToServiceRecord(SPP);
                else {
                    Method m = d.getClass().getMethod("createRfcommSocket", int.class);
                    s = (BluetoothSocket) m.invoke(d, 1);
                }
                try { a.cancelDiscovery(); } catch (Throwable ignored) { }
                s.connect();
                sock = s;
                used = names[i];
                l.onLine("SPP connected via " + used);
                attempts.append(names[i]).append("=OK");
                break;
            } catch (Throwable t) {
                attempts.append(names[i]).append("=").append(AdapterInfo.err(t)).append("; ");
                l.onLine("  failed: " + AdapterInfo.err(t));
                try { if (s != null) s.close(); } catch (Throwable ignored) { }
            }
        }
        if (sock == null) {
            l.onDone(false, "all SPP methods failed. " + attempts);
            return;
        }

        try {
            InputStream in = sock.getInputStream();
            OutputStream out = sock.getOutputStream();
            String atz = command(in, out, "ATZ", 5000);
            l.onLine("ATZ → " + fmt(atz));
            String ati = command(in, out, "ATI", 3000);
            l.onLine("ATI → " + fmt(ati));
            String atrv = command(in, out, "ATRV", 3000);
            l.onLine("ATRV → " + fmt(atrv));
            l.onDone(true, "SPP OK via " + used + ". ATZ=[" + fmt(atz) + "] ATI=[" + fmt(ati) + "] ATRV=[" + fmt(atrv) + "]");
        } catch (Throwable t) {
            l.onDone(false, "connected via " + used + " but I/O failed: " + AdapterInfo.err(t));
        } finally {
            try { sock.close(); } catch (Throwable ignored) { }
        }
    }

    private static String command(InputStream in, OutputStream out, String cmd, long timeoutMs) throws Exception {
        while (in.available() > 0) in.read();
        out.write((cmd + "\r").getBytes("US-ASCII"));
        out.flush();
        StringBuilder sb = new StringBuilder();
        long end = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < end) {
            if (in.available() > 0) {
                int c = in.read();
                if (c < 0) throw new Exception("link closed while waiting for " + cmd);
                if (c == '>') return sb.toString();
                if (c != '\0') sb.append((char) c);
            } else {
                try { Thread.sleep(15); } catch (InterruptedException e) { throw new Exception("interrupted"); }
            }
        }
        throw new Exception("timeout on " + cmd + " (got: " + fmt(sb.toString()) + ")");
    }

    private static void sleep(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }

    static String fmt(String s) {
        if (s == null) return "";
        return s.replace("\r", "\\r").replace("\n", "\\n").trim();
    }
}
