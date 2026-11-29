package com.nathan.btscanner;

import android.content.Context;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Timestamped in-memory log, also appended to a session file. */
final class LogStore {
    private static final int MAX = 2000;
    private final List<String> lines = new ArrayList<String>();
    private final SimpleDateFormat fmt = new SimpleDateFormat("HH:mm:ss.SSS", Locale.US);
    private File session;

    void attach(Context ctx) {
        session = new File(writableDir(ctx), "bt-scanner-session.txt");
    }

    static File writableDir(Context ctx) {
        File[] candidates = { ctx.getExternalFilesDir(null), ctx.getFilesDir(), ctx.getCacheDir() };
        for (int i = 0; i < candidates.length; i++) {
            File dir = candidates[i];
            if (dir == null) continue;
            try { dir.mkdirs(); } catch (Throwable ignored) { }
            if (dir.isDirectory() && dir.canWrite()) return dir;
        }
        return ctx.getFilesDir();
    }

    synchronized void add(String msg) {
        String line = fmt.format(new Date()) + "  " + msg;
        lines.add(line);
        while (lines.size() > MAX) lines.remove(0);
        if (session != null) {
            try {
                FileWriter w = new FileWriter(session, true);
                w.write(line);
                w.write('\n');
                w.close();
            } catch (IOException ignored) { }
        }
    }

    synchronized String text() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < lines.size(); i++) {
            if (i > 0) sb.append('\n');
            sb.append(lines.get(i));
        }
        return sb.toString();
    }

    synchronized void clear() { lines.clear(); }

    synchronized File writeExport(Context ctx) throws IOException {
        File dir = writableDir(ctx);
        String name = "bt-scanner-" + new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date()) + ".txt";
        File out = new File(dir, name);
        FileWriter w = new FileWriter(out);
        w.write(text());
        w.write('\n');
        w.close();
        return out;
    }
}
