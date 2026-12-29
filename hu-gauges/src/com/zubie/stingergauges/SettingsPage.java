package com.zubie.stingergauges;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Settings tab: section list on the left, the chosen section on the right. */
final class SettingsPage {
    static final String[] SECTIONS = { "General", "Auto-log", "Drive-mode theme", "Issue markers", "Calibration", "Dyno vehicle", "Tabs & screen lock" };
    static final int GENERAL = 0, AUTOLOG = 1, THEME = 2, MARKERS = 3, CALIB = 4, DYNO = 5, TABS = 6;
    private final MainActivity a;
    final LinearLayout root;
    private final LinearLayout body;
    private final List<Button> nav = new ArrayList<Button>();
    int section = -1;
    private TextView live1, live2;

    SettingsPage(MainActivity act) {
        a = act;
        root = new LinearLayout(a);
        root.setPadding(dp(10), dp(10), dp(10), dp(10));
        LinearLayout left = Ui.card(a);
        left.setPadding(dp(8), dp(8), dp(8), dp(8));
        for (int i = 0; i < SECTIONS.length; i++) {
            final int idx = i;
            Button b = Ui.pill(a, SECTIONS[i], new View.OnClickListener() { public void onClick(View v) { show(idx); } });
            b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(58)); lp.setMargins(0, dp(3), 0, dp(3));
            left.addView(b, lp);
            nav.add(b);
        }
        TextView ro = Ui.text(a, "Read-only: getter calls and passive drive-mode and climate listeners. No OBD, no CAN writes, no ECU programming.", 14, Ui.OK);
        ro.setPadding(dp(6), dp(10), dp(6), 0);
        left.addView(ro);
        ScrollView lsv = new ScrollView(a);
        lsv.setBackgroundDrawable(left.getBackground());
        left.setBackgroundDrawable(null);
        lsv.addView(left);
        root.addView(lsv, new LinearLayout.LayoutParams(dp(270), -1));
        ScrollView sv = new ScrollView(a);
        body = Ui.card(a);
        body.setPadding(dp(22), dp(12), dp(22), dp(12));
        sv.addView(body);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1f); lp.leftMargin = dp(10);
        root.addView(sv, lp);
        show(GENERAL);
    }

    private int dp(float v) { return Ui.dp(a, v); }

    void show(int s) {
        section = s;
        for (int i = 0; i < nav.size(); i++) { Ui.recolor(a, nav.get(i), i == s ? 0xFF1B3A5C : 0xFF222B36); nav.get(i).setTextColor(i == s ? Color.WHITE : 0xFFB8C4CE); }
        body.removeAllViews();
        live1 = live2 = null;
        switch (s) {
            case GENERAL: general(); break;
            case AUTOLOG: autolog(); break;
            case THEME: theme(); break;
            case MARKERS: markers(); break;
            case CALIB: calib(); break;
            case TABS: tabs(); break;
            default: dyno(); break;
        }
        refresh();
    }

    private TextView note(String s) { TextView t = Ui.text(a, s, 14, Ui.DIM); t.setPadding(0, dp(6), 0, dp(6)); return t; }

    private void general() {
        body.addView(Ui.header(a, "General"));
        body.addView(Ui.sw(a, "Demo mode (simulated car)", Hub.demo, new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton c, boolean v) { Hub.setDemo(a, v); } }));
        body.addView(Ui.sw(a, "Show splash screen at start", Hub.prefs.getBoolean("splash", true), new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton c, boolean v) { Hub.prefs.edit().putBoolean("splash", v).commit(); } }));
        body.addView(Ui.sw(a, "Log whole drives (start when moving, stop 2 min after parking)", Hub.autoLog, new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton c, boolean v) { Hub.autoLog = v; Hub.prefs.edit().putBoolean("autolog", v).commit(); } }));
        body.addView(Ui.sw(a, "Performance timer auto-arm", Hub.perf.autoArm, new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton c, boolean v) { Hub.perf.autoArm = v; Hub.prefs.edit().putBoolean("autoarm", v).commit(); } }));
        body.addView(Ui.sw(a, "Timer: 1-ft rollout (drag-strip style)", Perf.rollout, new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton c, boolean v) { Perf.rollout = v; Hub.prefs.edit().putBoolean("rollout", v).commit(); } }));
        LinearLayout row = new LinearLayout(a);
        final Button rate = Ui.pill(a, "Sample rate: " + Hub.hz + " Hz", null);
        rate.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            final int[] hz = { 5, 10, 20, 30 };
            new AlertDialog.Builder(a).setTitle("Sample rate").setItems(new String[] { "5 Hz", "10 Hz", "20 Hz", "30 Hz" }, new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) { Hub.hz = hz[w]; Hub.prefs.edit().putInt("hz", hz[w]).commit(); rate.setText("Sample rate: " + hz[w] + " Hz"); } }).show(); } });
        row.addView(rate);
        row.addView(Ui.pill(a, "Reset trip", new View.OnClickListener() { public void onClick(View v) { Hub.resetTrip(); a.toast("Trip reset"); } }));
        body.addView(row);
        body.addView(note("Polling faster than the head unit refreshes a signal only repeats values; the Self-test tab shows each signal's real update rate."));
    }

    private void tabs() {
        body.addView(Ui.header(a, "Top bar and screen lock"));
        LinearLayout modes = new LinearLayout(a);
        for (int i = 0; i < Kiosk.MODES.length; i++) {
            final int m = i;
            Button b = Ui.pill(a, Kiosk.MODES[i] + (i == Kiosk.AUTO ? " (default)" : ""), new View.OnClickListener() { public void onClick(View v) {
                Kiosk.setMode(m); if (m == Kiosk.SHOWN && a.locked) a.unlock(); show(TABS); } });
            if (i == Kiosk.mode()) Ui.recolor(a, b, 0xFF1B3A5C);
            modes.addView(b);
        }
        body.addView(modes);
        body.addView(Ui.stepper(a, "Hide tabs and lock touch after no touch for", "s", 1, 0, new Ui.Num() {
            public float get() { return Kiosk.timeout(); } public void set(float v) { Kiosk.setTimeout(v); } }));
        LinearLayout r = new LinearLayout(a);
        r.addView(Ui.pill(a, "Reset timeout to 10 s", new View.OnClickListener() { public void onClick(View v) { Kiosk.resetTimeout(); show(TABS); } }));
        body.addView(r);
        body.addView(Ui.sw(a, "Show a small lock icon while locked", Kiosk.lockIcon(), new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton c, boolean v) { Kiosk.setLockIcon(v); } }));
        body.addView(note("Auto-hide: after the timeout the tabs hide, the gauges go full screen and taps, long-presses and swipes are ignored. "
                + "Double-tap anywhere to unlock and bring the tabs back; any touch restarts the timer. Always hidden: same, but the tabs hide again soon after you leave "
                + "Settings, and a double-tap shows them for the timeout. Never hides on Settings or Self-test, while editing the dashboard, or with a menu or dialog open."));

        body.addView(Ui.header(a, "Tabs in the tab bar"));
        final List<Integer> order = Kiosk.order();
        for (int k = 0; k < order.size(); k++) {
            final int t = order.get(k);
            LinearLayout row = new LinearLayout(a);
            row.setGravity(Gravity.CENTER_VERTICAL);
            android.widget.CheckBox cb = new android.widget.CheckBox(a);
            cb.setText(MainActivity.TABS[t] + (t == MainActivity.T_SET ? "  (always shown, so Settings stays reachable)" : ""));
            cb.setTextSize(18); cb.setTextColor(Color.WHITE);
            cb.setChecked(Kiosk.shown(t));
            cb.setEnabled(t != MainActivity.T_SET);
            cb.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                public void onCheckedChanged(CompoundButton c, boolean v) { Kiosk.setShown(t, v); a.applyTabs(); } });
            row.addView(cb, new LinearLayout.LayoutParams(0, dp(54), 1f));
            Button up = Ui.pill(a, "↑", new View.OnClickListener() { public void onClick(View v) { Kiosk.move(t, -1); a.applyTabs(); show(TABS); } });
            Button dn = Ui.pill(a, "↓", new View.OnClickListener() { public void onClick(View v) { Kiosk.move(t, 1); a.applyTabs(); show(TABS); } });
            up.setEnabled(k > 0); dn.setEnabled(k < order.size() - 1);
            if (k == 0) up.setTextColor(Ui.DIM);
            if (k == order.size() - 1) dn.setTextColor(Ui.DIM);
            row.addView(up, new LinearLayout.LayoutParams(dp(64), dp(48)));
            row.addView(dn, new LinearLayout.LayoutParams(dp(64), dp(48)));
            body.addView(row);
        }
        body.addView(Ui.pill(a, "Reset tabs (all shown, default order)", new View.OnClickListener() { public void onClick(View v) { Kiosk.resetTabs(); a.applyTabs(); show(TABS); } }));
        body.addView(note("A hidden tab only leaves the tab bar. Logging, auto-log, the timer, the dyno recorder and drive-mode theme swap keep running in the background."));
    }

    private void autolog() {
        body.addView(Ui.header(a, "Auto-log (accelerator pedal trigger)"));
        body.addView(Ui.sw(a, "Auto-log pulls (REC badge shows when recording)", AutoLog.on(), new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton c, boolean v) { AutoLog.setOn(v); } }));
        live1 = Ui.text(a, "", 15, 0xFFDDE6EE);
        body.addView(live1);
        for (final AutoLog.Cfg c : AutoLog.ALL)
            body.addView(Ui.stepper(a, c.label, c.unit, c.step, c.step < 1 ? 1 : 0, new Ui.Num() {
                public float get() { return AutoLog.v(c); } public void set(float v) { AutoLog.set(c, v); } }));
        body.addView(Ui.pill(a, "Reset to defaults (80 %, 0.3 s, 3 s, 30 %, 3 s, off, 120 s)", new View.OnClickListener() { public void onClick(View v) { AutoLog.resetDefaults(); show(AUTOLOG); } }));
        body.addView(note("Starts once the pedal stays at or above the start threshold for the hold time (and you're over the minimum speed, if set). "
                + "Keeps the seconds before the trigger, then stops when the pedal stays under the stop threshold for the post-trigger time, or at the max length. "
                + "Each pull is saved as its own log, e.g. pull_20261122_221530_pk_97mph_0.62g_355whp.csv, in Logs."));
    }

    private void theme() {
        body.addView(Ui.header(a, "Drive-mode theme swap"));
        body.addView(Ui.sw(a, "Switch layout automatically when the drive mode changes", ThemeSwap.enabled(), new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton c, boolean v) { ThemeSwap.setEnabled(v); } }));
        live1 = Ui.text(a, "", 16, Color.WHITE);
        live1.setPadding(0, dp(4), 0, dp(8));
        body.addView(live1);
        TextView h = Ui.text(a, "Value the head unit sends  →  layout", 15, Ui.DIM);
        body.addView(h);
        for (int i = 0; i <= ThemeSwap.MAX_RAW; i++) {
            final int raw = i;
            LinearLayout r = new LinearLayout(a);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.addView(Ui.text(a, ThemeSwap.RAW_LABEL[i], 17, i <= 4 ? Color.WHITE : 0xFFB8C4CE), new LinearLayout.LayoutParams(0, -2, 1f));
            final Button b = Ui.pill(a, label(ThemeSwap.target(i)), null);
            b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                final List<String> opts = new ArrayList<String>();
                opts.add(ThemeSwap.NO_CHANGE);
                for (Layouts.Layout l : Layouts.all) opts.add(l.name);
                String[] labels = new String[opts.size()];
                for (int k = 0; k < labels.length; k++) labels[k] = label(opts.get(k));
                new AlertDialog.Builder(a).setTitle(ThemeSwap.RAW_LABEL[raw]).setItems(labels, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { ThemeSwap.setTarget(raw, opts.get(w)); b.setText(label(opts.get(w))); } }).show(); } });
            r.addView(b, new LinearLayout.LayoutParams(dp(280), dp(52)));
            body.addView(r);
        }
        LinearLayout row = new LinearLayout(a);
        row.addView(Ui.pill(a, "Use OEM+ Sport now", new View.OnClickListener() { public void onClick(View v) { pick(Layouts.SPORT); } }));
        row.addView(Ui.pill(a, "Use OEM+ Comfort now", new View.OnClickListener() { public void onClick(View v) { pick(Layouts.COMFORT); } }));
        row.addView(Ui.pill(a, "Reset mapping", new View.OnClickListener() { public void onClick(View v) { ThemeSwap.resetMap(); show(THEME); } }));
        body.addView(row);
        body.addView(note("Drive mode is read from the BCM service's drive-mode listener (pushed on every change; values 0-4 proven on other Gen5W cars). "
                + "The Stinger's Sport+, Custom and Smart may arrive as 0 or as values above 4. Change modes with the car on and watch the value above, then map it. "
                + "If nothing ever arrives, use the Sport/Comfort button on the dashboard."));
    }

    private void pick(String name) {
        int i = Layouts.indexOf(name);
        if (i < 0) { Layouts.all.add(Layouts.preset(name)); i = Layouts.all.size() - 1; }
        Layouts.active = i; Layouts.save(); a.toast("Layout: " + name);
    }

    private static String label(String layout) { return layout.length() == 0 ? "(keep current)" : layout; }

    private void markers() {
        body.addView(Ui.header(a, "Issue markers"));
        body.addView(note("Flagged live and in replays on the Graph tab, and exportable as CSV. The OBD app's markers (throttle closing, boost, HPFP, AFR, timing, knock) need OBD data, so these use what the head unit has."));
        for (final Events.Th th : Events.ALL) {
            body.addView(Ui.sw(a, th.type, Events.on(th), new CompoundButton.OnCheckedChangeListener() {
                public void onCheckedChanged(CompoundButton c, boolean v) { Events.setOn(th, v); Events.reload(); } }));
            body.addView(Ui.stepper(a, "      " + th.label, th.unit, th.step, th.step < 1 ? 2 : 0, new Ui.Num() {
                public float get() { return Events.v(th); } public void set(float v) { Events.set(th, v); Events.reload(); } }));
        }
        body.addView(Ui.pill(a, "Reset markers to defaults", new View.OnClickListener() { public void onClick(View v) { Events.resetDefaults(); Events.reload(); show(MARKERS); } }));
    }

    private void calib() {
        body.addView(Ui.header(a, "Parking brake"));
        final TextView epb = Ui.text(a, "", 15, Color.WHITE);
        final Runnable upd = new Runnable() { public void run() {
            double raw = Hub.raw[Sig.PBRAKE];
            epb.setText("Raw value now: " + (Double.isNaN(raw) ? "—" : String.valueOf((int) raw)) + "   ·   value that means ON: " + VehicleSource.epbOnRaw()
                    + (Hub.prefs.contains("epbOnRaw") ? " (learned)" : " (default guess)")); } };
        upd.run();
        body.addView(epb);
        LinearLayout r0 = new LinearLayout(a);
        r0.addView(Ui.pill(a, "Parking brake is ON now (learn)", new View.OnClickListener() { public void onClick(View v) {
            double raw = Hub.raw[Sig.PBRAKE];
            if (Double.isNaN(raw)) { a.toast("No parking-brake reading yet"); return; }
            Hub.prefs.edit().putInt("epbOnRaw", (int) raw).commit(); upd.run(); a.toast("Parking brake ON = raw " + (int) raw); } }));
        r0.addView(Ui.pill(a, "Reset", new View.OnClickListener() { public void onClick(View v) { Hub.prefs.edit().remove("epbOnRaw").commit(); upd.run(); } }));
        body.addView(r0);
        body.addView(note("Set the parking brake, press Learn, then release it and check the gauge shows OFF. Self-test also lists both raw parking-brake readings."));
        body.addView(Ui.header(a, "Pedal & brake calibration"));
        live1 = Ui.text(a, "", 15, Color.WHITE);
        body.addView(live1);
        LinearLayout r1 = new LinearLayout(a);
        r1.addView(Ui.pill(a, "Pedal released", new View.OnClickListener() { public void onClick(View v) { Hub.cal.pedalMin = (float) Hub.raw[Sig.PEDAL]; Hub.cal.pedalAuto = false; Hub.cal.save(Hub.prefs); } }));
        r1.addView(Ui.pill(a, "Pedal floored", new View.OnClickListener() { public void onClick(View v) { Hub.cal.pedalMax = (float) Hub.raw[Sig.PEDAL]; Hub.cal.pedalAuto = false; Hub.cal.save(Hub.prefs); } }));
        r1.addView(Ui.pill(a, "Pedal auto", new View.OnClickListener() { public void onClick(View v) { Hub.cal.pedalAuto = true; Hub.cal.save(Hub.prefs); } }));
        body.addView(r1);
        LinearLayout r2 = new LinearLayout(a);
        r2.addView(Ui.pill(a, "Brake off", new View.OnClickListener() { public void onClick(View v) { Hub.cal.brakeMin = (float) Hub.raw[Sig.BRAKE]; Hub.cal.brakeAuto = false; Hub.cal.save(Hub.prefs); } }));
        r2.addView(Ui.pill(a, "Brake hard", new View.OnClickListener() { public void onClick(View v) { Hub.cal.brakeMax = (float) Hub.raw[Sig.BRAKE]; Hub.cal.brakeAuto = false; Hub.cal.save(Hub.prefs); } }));
        r2.addView(Ui.pill(a, "Brake auto", new View.OnClickListener() { public void onClick(View v) { Hub.cal.brakeAuto = true; Hub.cal.save(Hub.prefs); } }));
        body.addView(r2);
        body.addView(note("Park, ignition on. Hold the pedal at each end and tap the matching button. The pedal % drives auto-log, markers, the dyno trigger and the power estimate."));
        body.addView(Ui.header(a, "Lateral g estimate"));
        body.addView(Ui.stepper(a, "Steering ratio", ":1", 0.1f, 1, new Ui.Num() { public float get() { return Hub.cal.steerRatio; } public void set(float v) { Hub.cal.steerRatio = Math.max(8, Math.min(20, v)); Hub.cal.save(Hub.prefs); } }));
        body.addView(Ui.stepper(a, "Wheelbase", "m", 0.005f, 3, new Ui.Num() { public float get() { return Hub.cal.wheelbaseM; } public void set(float v) { Hub.cal.wheelbaseM = Math.max(2, Math.min(3.5f, v)); Hub.cal.save(Hub.prefs); } }));
        body.addView(note("Estimated from speed and steering angle (the head unit has no g-sensor path). Good for steady corners, not for slides."));
    }

    private void dyno() {
        body.addView(Ui.header(a, "Dyno vehicle (physics method)"));
        body.addView(note("Pick a 2022 US Stinger profile to fill weight, 8-speed ratios and final drive (3.538). You can still edit the numbers after."));
        LinearLayout profiles = new LinearLayout(a);
        profiles.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < DynoCfg.PROFILE_NAMES.length; i++) {
            final int id = i;
            profiles.addView(Ui.pill(a, DynoCfg.PROFILE_NAMES[i], new View.OnClickListener() {
                public void onClick(View v) { DynoCfg.applyProfile(id); show(DYNO); }
            }));
        }
        body.addView(profiles);
        Ui.Num[] nums = {
            new Ui.Num() { public float get() { return DynoCfg.massLb; } public void set(float v) { DynoCfg.massLb = Math.max(1500, Math.min(8000, v)); DynoCfg.save(); } },
            new Ui.Num() { public float get() { return DynoCfg.cd; } public void set(float v) { DynoCfg.cd = Math.max(0.1f, Math.min(1, v)); DynoCfg.save(); } },
            new Ui.Num() { public float get() { return DynoCfg.areaM2; } public void set(float v) { DynoCfg.areaM2 = Math.max(1, Math.min(5, v)); DynoCfg.save(); } },
            new Ui.Num() { public float get() { return DynoCfg.crr; } public void set(float v) { DynoCfg.crr = Math.max(0, Math.min(0.05f, v)); DynoCfg.save(); } },
            new Ui.Num() { public float get() { return DynoCfg.lossPct; } public void set(float v) { DynoCfg.lossPct = Math.max(0, Math.min(40, v)); DynoCfg.save(); } },
            new Ui.Num() { public float get() { return DynoCfg.altitudeFt; } public void set(float v) { DynoCfg.altitudeFt = Math.max(-500, Math.min(14000, v)); DynoCfg.save(); } },
            new Ui.Num() { public float get() { return DynoCfg.finalDrive; } public void set(float v) { DynoCfg.finalDrive = Math.max(2, Math.min(5, v)); DynoCfg.save(); } },
            new Ui.Num() { public float get() { return DynoCfg.tireIn; } public void set(float v) { DynoCfg.tireIn = Math.max(20, Math.min(34, v)); DynoCfg.save(); } } };
        String[] labels = { "Weight incl. driver + fuel", "Drag coefficient Cd", "Frontal area", "Rolling resistance Crr", "Drivetrain loss (crank estimate)", "Altitude (for air pressure)", "Final drive ratio", "Tire diameter" };
        String[] units = { "lb", "", "m²", "", "%", "ft", ":1", "in" };
        float[] steps = { 25, 0.01f, 0.02f, 0.001f, 1, 100, 0.01f, 0.1f };
        int[] dec = { 0, 2, 2, 3, 0, 0, 2, 1 };
        for (int i = 0; i < nums.length; i++) body.addView(Ui.stepper(a, labels[i], units[i], steps[i], dec[i], nums[i]));
        body.addView(Ui.sw(a, "SAE J1349 weather correction (uses outside temp if reported, else 77 °F)", DynoCfg.sae, new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton c, boolean v) { DynoCfg.sae = v; DynoCfg.save(); } }));
        body.addView(Ui.pill(a, "Reset to 3.3TT RWD defaults", new View.OnClickListener() { public void onClick(View v) { DynoCfg.reset(); show(DYNO); } }));
        body.addView(note("Default is 2022 Stinger 3.3TT RWD: about 4,029 lb with driver and fuel (3,829 curb + 200), official final drive 3.538, GT1/GT2 8-speed ratios 3.665 / 2.396 / 1.610 / 1.190 / 1.000 / 0.826 / 0.643 / 0.556. 2.5T uses the GT-Line ratios. Cd 0.30; frontal area 2.14 m² is assumed. 2.5T AWD curb is estimated. The head unit has no RPM or boost signal; enter a gear only to plot an rpm axis. "
                + "Use a flat, straight, empty road and the same stretch for comparisons; the method only sees speed changes, so wind and grade show up as power."));
    }

    /** Live text, called from MainActivity's slow refresh. */
    void refresh() {
        if (live1 == null) return;
        if (section == AUTOLOG) {
            float now = Hub.histCount > 0 ? Hub.histT[Hub.histIndex(Hub.histCount - 1)] : 0;
            live1.setText("Trigger: " + AutoLog.triggerSource() + "\nPedal now: " + Sig.format(Sig.PEDAL, Hub.now[Sig.PEDAL]) + " %   ·   "
                    + (AutoLog.recording() ? String.format(Locale.US, "RECORDING pull (%.1f s)", AutoLog.elapsed(now)) : AutoLog.on() ? "waiting for the trigger" : "off")
                    + (AutoLog.lastSaved != null ? "\nLast saved: " + AutoLog.lastSaved : ""));
            live1.setTextColor(AutoLog.recording() ? Ui.WARN : 0xFFDDE6EE);
        } else if (section == THEME) {
            String src = Hub.ok[Sig.DMODE] ? "Value now: " + MainActivity.trim(Hub.raw[Sig.DMODE]) + "  (" + Sig.format(Sig.DMODE, Hub.now[Sig.DMODE]) + ")  via " + Hub.via[Sig.DMODE]
                    : "Value now: none (" + BcmDriveMode.status + ")";
            live1.setText(src + "\n" + ThemeSwap.status());
            live1.setTextColor(ThemeSwap.available ? Color.WHITE : Ui.AMBER);
        } else if (section == CALIB) {
            Calib c = Hub.cal;
            live1.setText(String.format(Locale.US, "Pedal raw now %s  (seen %s – %s)  →  %s %%   ·   mode: %s\nBrake raw now %s  (max seen %s)  →  %s %%   ·   mode: %s",
                    MainActivity.trimN(Hub.raw[Sig.PEDAL]), MainActivity.trimN(c.pedalSeenMin), MainActivity.trimN(c.pedalSeenMax), Sig.format(Sig.PEDAL, Hub.now[Sig.PEDAL]),
                    c.pedalAuto ? "auto (percent)" : String.format(Locale.US, "%.1f → %.1f", c.pedalMin, c.pedalMax),
                    MainActivity.trimN(Hub.raw[Sig.BRAKE]), MainActivity.trimN(c.brakeSeenMax), Sig.format(Sig.BRAKE, Hub.now[Sig.BRAKE]),
                    c.brakeAuto ? "auto (max seen = 100 %)" : String.format(Locale.US, "%.1f → %.1f", c.brakeMin, c.brakeMax)));
        }
    }
}
