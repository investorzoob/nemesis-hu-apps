package com.nathan.btscanner;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Finds a writable USB stick on the head unit and writes into <stick>/BtScanner/. */
final class Usb {
    private Usb() { }

    static List<File> roots() {
        List<File> l = new ArrayList<File>();
        String[] first = {
            "/storage/usb0", "/storage/usb1", "/storage/usb2",
            "/mnt/media_rw/usb0", "/storage/usbdisk", "/mnt/usb_storage"
        };
        for (String r : first) l.add(new File(r));
        for (String base : new String[] { "/storage", "/mnt", "/mnt/media_rw" }) {
            File[] kids = new File(base).listFiles();
            if (kids != null) {
                for (File f : kids) {
                    if (f.getName().toLowerCase(Locale.US).contains("usb") && !l.contains(f)) l.add(f);
                }
            }
        }
        return l;
    }

    static File dir() throws IOException {
        for (File root : roots()) {
            if (!root.isDirectory() || !root.canWrite()) continue;
            File out = new File(root, "BtScanner");
            out.mkdirs();
            if (out.isDirectory() && out.canWrite()) return out;
        }
        throw new IOException("No USB drive found. Plug a FAT32/exFAT stick into the head unit.");
    }

    static File copyToStick(File src) throws IOException {
        File dest = new File(dir(), src.getName());
        FileInputStream in = new FileInputStream(src);
        FileOutputStream out = new FileOutputStream(dest);
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        in.close();
        out.close();
        return dest;
    }
}
