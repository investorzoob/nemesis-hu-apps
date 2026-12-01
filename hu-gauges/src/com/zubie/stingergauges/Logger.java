package com.zubie.stingergauges;

import android.content.Context;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Manual / "when moving" CSV logging of every channel. Pedal-triggered pull logs are in {@link AutoLog}. */
public final class Logger {
    private File dir;
    private CsvLog log;
    private long stoppedSince = -1;

    public void init(Context c) {
        if (dir == null) { dir = new File(c.getFilesDir(), "logs"); dir.mkdirs(); }
    }

    File dir() { return dir; }
    public boolean recording() { return log != null; }
    public File current() { CsvLog l = log; return l == null ? null : l.file; }
    public int rows() { CsvLog l = log; return l == null ? 0 : l.rows; }

    public synchronized void start() {
        if (log != null) return;
        try {
            log = new CsvLog(new File(dir, "drive_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date()) + (Hub.demo ? "_demo" : "") + ".csv"));
        } catch (IOException e) { log = null; }
    }

    public synchronized void stop() {
        if (log != null) log.close();
        log = null;
    }

    void autoTick(double mph, long now) {
        if (log == null && mph > 3) start();
        if (log != null) {
            if (mph < 0.5) { if (stoppedSince < 0) stoppedSince = now; else if (now - stoppedSince > 120000) stop(); }
            else stoppedSince = -1;
        }
    }

    synchronized void write(float t, double[] v) {
        if (log == null) return;
        try { log.row(t, v); } catch (IOException e) { stop(); }
    }

    /** Every log (drives and pedal-triggered pulls), newest first. */
    public List<File> files() {
        File[] f = dir == null ? null : dir.listFiles();
        List<File> l = new ArrayList<File>(f == null ? Collections.<File>emptyList() : Arrays.asList(f));
        Collections.sort(l, new Comparator<File>() { public int compare(File a, File b) {
            String x = stamp(a.getName()), y = stamp(b.getName()); return y.compareTo(x); } });
        return l;
    }

    /** yyyyMMdd_HHmmss part of a log name (drive_..., pull_..., or v0.1 drive-yyyyMMdd-HHmmss). */
    static String stamp(String n) {
        String s = n.replace('-', '_');
        int i = s.indexOf('_');
        return i >= 0 && s.length() >= i + 16 ? s.substring(i + 1, i + 16) : s;
    }

    /** Copies every log, pull, dyno run and the timer results to <USB>/HUGauges/. */
    public String exportAll() throws IOException {
        File out = Usb.dir();
        for (File f : files()) Usb.copy(f, new File(out, f.getName()));
        for (DynoRun r : DynoRun.all()) Usb.copy(r.file, new File(out, r.file.getName()));
        FileWriter pw = new FileWriter(new File(out, "perf-results.csv"));
        pw.write(Hub.perf.csv());
        pw.close();
        return out.getPath();
    }
}
