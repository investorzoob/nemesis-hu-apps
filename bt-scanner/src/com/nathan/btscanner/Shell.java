package com.nathan.btscanner;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/** Run a command, optionally through su, with a timeout. Used for root pairing and hotspot. */
final class Shell {
    private Shell() { }

    static boolean isUid0() {
        try { return android.os.Process.myUid() == 0; } catch (Throwable t) { return false; }
    }

    static String run(String cmd, int timeoutMs) {
        return run(new String[] { "sh", "-c", cmd }, timeoutMs);
    }

    static String run(String[] argv, int timeoutMs) {
        java.lang.Process p = null;
        try {
            p = Runtime.getRuntime().exec(argv);
            Worker w = new Worker(p);
            w.start();
            w.join(timeoutMs);
            if (w.done) {
                return format(w.code, w.out, w.err);
            }
            try { p.destroy(); } catch (Throwable ignored) { }
            return "TIMEOUT after " + timeoutMs + " ms\n" + format(-1, w.out, w.err);
        } catch (Throwable t) {
            return "exec failed: " + AdapterInfo.err(t);
        }
    }

    /** If we are already uid 0, run the command directly; otherwise try su. */
    static String su(String cmd, int timeoutMs) {
        if (isUid0()) {
            return "uid=0, running without su:\n" + run(cmd, timeoutMs);
        }
        String[][] variants = {
            { "su", "-c", cmd },
            { "su", "0", "sh", "-c", cmd },
            { "/system/xbin/su", "-c", cmd },
            { "/system/bin/su", "-c", cmd },
        };
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < variants.length; i++) {
            String r = run(variants[i], timeoutMs);
            sb.append("$ ").append(join(variants[i])).append('\n').append(r);
            if (looksLikeOk(r) || !looksLikeNoSu(r)) {
                return sb.toString();
            }
            if (i < variants.length - 1) sb.append("\n— next su variant —\n");
        }
        return sb.toString();
    }

    static String which(String name) {
        String r = run("command -v " + name + " 2>/dev/null; ls -l /system/bin/" + name
                + " /system/xbin/" + name + " 2>/dev/null", 2000);
        return r;
    }

    static String readFile(String path, int maxBytes) {
        try {
            File f = new File(path);
            if (!f.exists()) return path + ": missing";
            if (!f.canRead()) return path + ": not readable";
            InputStream in = new java.io.FileInputStream(f);
            try {
                byte[] buf = new byte[Math.min(maxBytes, 8192)];
                int n = in.read(buf);
                if (n <= 0) return path + ": empty";
                return new String(buf, 0, n, "UTF-8").trim();
            } finally {
                try { in.close(); } catch (Throwable ignored) { }
            }
        } catch (Throwable t) {
            return path + ": " + AdapterInfo.err(t);
        }
    }

    static String join(String[] a) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < a.length; i++) {
            if (i > 0) sb.append(' ');
            sb.append(a[i]);
        }
        return sb.toString();
    }

    private static boolean looksLikeNoSu(String r) {
        String s = r == null ? "" : r.toLowerCase();
        return s.contains("not found") || s.contains("permission denied")
                || s.contains("exec failed") || s.contains("no such file");
    }

    private static boolean looksLikeOk(String r) {
        if (r == null) return false;
        return r.contains("exit=0") || r.contains("ROOTBT_OK");
    }

    private static String format(int code, String out, String err) {
        StringBuilder sb = new StringBuilder();
        if (code >= 0) sb.append("exit=").append(code);
        if (out != null && out.length() > 0) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(out.trim());
        }
        if (err != null && err.length() > 0) {
            if (sb.length() > 0) sb.append('\n');
            sb.append("stderr: ").append(err.trim());
        }
        return sb.length() == 0 ? "(no output)" : sb.toString();
    }

    private static final class Worker extends Thread {
        final java.lang.Process p;
        volatile boolean done;
        volatile int code = -1;
        volatile String out = "", err = "";
        Worker(java.lang.Process p) { this.p = p; setDaemon(true); }
        public void run() {
            try {
                out = slurp(p.getInputStream());
                err = slurp(p.getErrorStream());
                code = p.waitFor();
            } catch (Throwable t) {
                err = (err == null ? "" : err + "\n") + AdapterInfo.err(t);
            } finally {
                done = true;
            }
        }
        private static String slurp(InputStream in) {
            try {
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                byte[] buf = new byte[1024];
                int n;
                int total = 0;
                while ((n = in.read(buf)) > 0) {
                    bos.write(buf, 0, n);
                    total += n;
                    if (total > 20000) break;
                }
                return bos.toString("UTF-8");
            } catch (Throwable t) {
                return "";
            }
        }
    }
}
