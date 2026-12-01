package com.zubie.stingergauges;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Dyno tab: arm / record a pull, pick runs to compare, export PNG / CSV to USB. */
final class DynoPage {
    private final MainActivity a;
    final LinearLayout root;
    final DynoChartView chart;
    private final TextView status;
    private final Button armBtn, gearBtn, smoothBtn, crankBtn;
    private final LinearLayout runList;
    private int shownRuns = -1;
    private DynoRun shownLast;

    DynoPage(MainActivity act) {
        a = act;
        root = new LinearLayout(a);
        root.setPadding(Ui.dp(a, 10), Ui.dp(a, 10), Ui.dp(a, 10), Ui.dp(a, 10));
        LinearLayout left = Ui.card(a);
        left.setPadding(Ui.dp(a, 12), Ui.dp(a, 10), Ui.dp(a, 12), Ui.dp(a, 10));
        TextView h = Ui.text(a, "Dyno · physics method", 19, Ui.ACCENT);
        h.setTypeface(Typeface.DEFAULT_BOLD);
        left.addView(h);
        status = Ui.text(a, "", 15, Color.WHITE);
        status.setMinLines(3);
        left.addView(status);
        LinearLayout r1 = new LinearLayout(a);
        armBtn = Ui.pill(a, "Arm", new View.OnClickListener() { public void onClick(View v) { if (Hub.dyno.state == DynoRecorder.State.IDLE) Hub.dyno.arm(); else Hub.dyno.disarm(); refresh(); } });
        armBtn.setMinWidth(Ui.dp(a, 110));
        r1.addView(armBtn);
        gearBtn = Ui.pill(a, "", new View.OnClickListener() { public void onClick(View v) { pickGear(); } });
        r1.addView(gearBtn);
        left.addView(r1);
        LinearLayout r2 = new LinearLayout(a);
        smoothBtn = Ui.pill(a, "", new View.OnClickListener() { public void onClick(View v) { DynoCfg.smoothing = (DynoCfg.smoothing + 1) % 4; DynoCfg.save(); reload(); } });
        r2.addView(smoothBtn);
        crankBtn = Ui.pill(a, "", new View.OnClickListener() { public void onClick(View v) { DynoCfg.showCrank = !DynoCfg.showCrank; DynoCfg.save(); reload(); } });
        r2.addView(crankBtn);
        left.addView(r2);
        TextView rl = Ui.text(a, "Saved runs (tap to show / compare up to 4)", 15, Ui.DIM);
        rl.setPadding(0, Ui.dp(a, 6), 0, 0);
        left.addView(rl);
        runList = new LinearLayout(a);
        runList.setOrientation(LinearLayout.VERTICAL);
        ScrollView sv = new ScrollView(a);
        sv.addView(runList);
        left.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
        LinearLayout r3 = new LinearLayout(a);
        r3.addView(Ui.pill(a, "PNG → USB", new View.OnClickListener() { public void onClick(View v) { exportPng(); } }));
        r3.addView(Ui.pill(a, "CSV → USB", new View.OnClickListener() { public void onClick(View v) { exportCsv(); } }));
        r3.addView(Ui.pill(a, "Setup…", new View.OnClickListener() { public void onClick(View v) { a.openSettings(SettingsPage.DYNO); } }));
        left.addView(r3);
        root.addView(left, new LinearLayout.LayoutParams(Ui.dp(a, 420), -1));
        chart = new DynoChartView(a);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1f); lp.leftMargin = Ui.dp(a, 10);
        root.addView(chart, lp);
        reload();
    }

    private void pickGear() {
        String[] items = new String[9];
        items[0] = "Not set (x axis = speed, no torque)";
        for (int g = 1; g <= 8; g++) items[g] = DynoRecorder.ord(g) + " gear  (ratio " + DynoCfg.RATIOS[g - 1] + ")";
        new AlertDialog.Builder(a).setTitle("Gear held during the pull").setItems(items, new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface d, int w) { DynoCfg.gear = w; DynoCfg.save(); reload(); } }).show();
    }

    void reload() {
        gearBtn.setText(DynoCfg.gear == 0 ? "Gear: not set" : "Gear: " + DynoRecorder.ord(DynoCfg.gear));
        smoothBtn.setText(DynoMath.SMOOTH[DynoCfg.smoothing]);
        crankBtn.setText(DynoCfg.showCrank ? "Crank est.: on" : "Crank est.: off");
        chart.curves = DynoMath.selectedCurves();
        chart.invalidate();
        buildRuns();
    }

    private void buildRuns() {
        runList.removeAllViews();
        List<DynoRun> runs = DynoRun.all();
        shownRuns = runs.size();
        if (runs.isEmpty()) runList.addView(Ui.text(a, "No runs yet.", 16, Ui.DIM));
        SimpleDateFormat df = new SimpleDateFormat("MMM d h:mm a", Locale.US);
        int k = 0;
        for (final DynoRun r : runs) {
            boolean sel = DynoMath.selected.contains(r.file.getName());
            int idx = sel ? DynoMath.selected.indexOf(r.file.getName()) : -1;
            float lo = Float.MAX_VALUE, hi = 0;
            for (float v : r.mph) { lo = Math.min(lo, v); hi = Math.max(hi, v); }
            Button b = Ui.pill(a, (sel ? "✓ " : "   ") + r.name + String.format(Locale.US, "  ·  %.0f–%.0f mph  ·  %s", lo, hi, df.format(new Date(r.at))), new View.OnClickListener() {
                public void onClick(View v) {
                    String n = r.file.getName();
                    if (DynoMath.selected.contains(n)) DynoMath.selected.remove(n); else { DynoMath.selected.add(n); while (DynoMath.selected.size() > 4) DynoMath.selected.remove(0); }
                    DynoMath.saveSel(); reload(); } });
            b.setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) {
                new AlertDialog.Builder(a).setTitle("Delete " + r.name + "?").setPositiveButton("Delete", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { r.file.delete(); DynoMath.selected.remove(r.file.getName()); DynoMath.saveSel(); reload(); } }).setNegativeButton("Cancel", null).show();
                return true; } });
            b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            b.setTextSize(15);
            if (sel) b.setTextColor(DynoChartView.RUN_COL[chartIndex(r) % 4]);
            runList.addView(b, new LinearLayout.LayoutParams(-1, Ui.dp(a, 52)));
            if (++k >= 30) break;
        }
    }

    private int chartIndex(DynoRun r) {
        for (int i = 0; i < chart.curves.size(); i++) if (chart.curves.get(i).run.file.equals(r.file)) return i;
        return 0;
    }

    void refresh() {
        DynoRecorder.State st = Hub.dyno.state;
        armBtn.setText(st == DynoRecorder.State.IDLE ? "Arm" : "Disarm");
        Ui.recolor(a, armBtn, st == DynoRecorder.State.IDLE ? 0xFF222B36 : st == DynoRecorder.State.ARMED ? 0xFF1B5E20 : 0xFFB71C1C);
        String live = st == DynoRecorder.State.IDLE ? "" : String.format(Locale.US, "\n%s mph · pedal %s %%%s", Sig.format(Sig.SPEED, Hub.now[Sig.SPEED]),
                Sig.format(Sig.PEDAL, Hub.now[Sig.PEDAL]), st == DynoRecorder.State.RECORDING ? " · " + Hub.dyno.samples() + " samples" : "");
        status.setText(Hub.dyno.message + live);
        if (Hub.dyno.lastRun != shownLast || DynoRun.dir().list().length != shownRuns) { shownLast = Hub.dyno.lastRun; reload(); }
    }

    private void exportPng() {
        if (chart.curves.isEmpty()) { a.toast("Nothing to export"); return; }
        try {
            Bitmap b = chart.toBitmap(1920, 1080);
            File f = new File(Usb.dir(), "dyno_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date()) + ".png");
            FileOutputStream o = new FileOutputStream(f); b.compress(Bitmap.CompressFormat.PNG, 100, o); o.close(); b.recycle();
            a.toast("Saved " + f.getPath());
        } catch (Exception e) { a.toast(e.getMessage()); }
    }

    private void exportCsv() {
        if (chart.curves.isEmpty()) { a.toast("Nothing to export"); return; }
        try { a.toast("Saved " + Usb.write("dyno_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date()) + ".csv", DynoMath.csv(chart.curves)).getPath()); }
        catch (Exception e) { a.toast(e.getMessage()); }
    }
}
