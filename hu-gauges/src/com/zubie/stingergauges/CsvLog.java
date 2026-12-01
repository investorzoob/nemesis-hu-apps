package com.zubie.stingergauges;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.util.Locale;

/** One CSV log file: time_s plus every channel (blank when the car did not report it). */
final class CsvLog {
    final File file;
    private final BufferedWriter w;
    private long lastFlush;
    int rows;

    CsvLog(File f) throws IOException {
        file = f;
        w = new BufferedWriter(new FileWriter(f));
        StringBuilder h = new StringBuilder("time_s");
        for (String c : Sig.CSV) h.append(',').append(c);
        w.write(h.append('\n').toString());
    }

    void row(float t, double[] v) throws IOException {
        StringBuilder b = new StringBuilder(180);
        b.append(String.format(Locale.US, "%.2f", t));
        for (int c = 0; c < Sig.COUNT; c++) {
            b.append(',');
            if (!Double.isNaN(v[c])) b.append(String.format(Locale.US, "%.3f", v[c]));
        }
        w.write(b.append('\n').toString());
        rows++;
        long now = System.currentTimeMillis();
        if (now - lastFlush > 2000) { w.flush(); lastFlush = now; }
    }

    void close() { try { w.close(); } catch (IOException ignored) { } }
}
