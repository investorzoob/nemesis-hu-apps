package com.zubie.stingergauges;

import android.os.Environment;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FileWriter;
import java.io.IOException;

/** Finds a writable USB stick on the head unit and writes into <stick>/HUGauges/. */
final class Usb {
    private Usb() { }
    static File dir() throws IOException {
        String[] roots = { "/storage/usb0", "/storage/usb1", "/storage/usb2", "/mnt/media_rw/usb0",
                Environment.getExternalStorageDirectory().getPath() };
        for (String r : roots) {
            File root = new File(r);
            if (!root.isDirectory() || !root.canWrite()) continue;
            File out = new File(root, "HUGauges");
            out.mkdirs();
            if (out.isDirectory()) return out;
        }
        throw new IOException("No USB drive found. Plug a FAT32/exFAT stick into the head unit.");
    }

    static File write(String name, String body) throws IOException {
        File f = new File(dir(), name);
        FileWriter w = new FileWriter(f);
        w.write(body);
        w.close();
        return f;
    }

    static void copy(File a, File b) throws IOException {
        FileInputStream in = new FileInputStream(a);
        FileOutputStream out = new FileOutputStream(b);
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        in.close(); out.close();
    }
}
