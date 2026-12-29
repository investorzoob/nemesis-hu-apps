package com.zubie.stingergauges;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public final class MainActivity extends Activity {
    static final int BG = GaugeRenderer.BG, CARD = GaugeRenderer.CARD, ACCENT = GaugeRenderer.ACCENT, DIM = GaugeRenderer.DIM, OK = GaugeRenderer.OK, WARN = GaugeRenderer.WARN;
    static final String[] TABS = { "Dash", "Graph", "Timer", "Dyno", "Logs", "Self-test", "Settings" };
    static final int T_DASH = 0, T_GRAPH = 1, T_TIMER = 2, T_DYNO = 3, T_LOGS = 4, T_SELF = 5, T_SET = 6;

    private final Handler ui = new Handler();
    private FrameLayout content;
    private final List<Button> tabButtons = new ArrayList<Button>();
    private final List<TabIcon> tabIcons = new ArrayList<TabIcon>();
    private LinearLayout dashTools;
    private TextView recBadge, demoBadge, statusText;
    private int tab = -1;
    private DashboardView dash;
    private GraphView graph;
    private Button editBtn, addBtn, layoutBtn, themeBtn;
    private SettingsPage settingsPage;
    private DynoPage dynoPage;
    private View splash;
    private LinearLayout evList;
    private TextView evHeader, stTheme, stExtras;
    private View stSignals, stProbe;
    private TextView prTitle, prSummary, prBody;
    private int probeMode; // 0 signals, 1 diagnostics, 2 bluetooth
    private Button prRun;
    private int evShown = -1;
    private List<Events.Ev> evCurrent = new ArrayList<Events.Ev>();
    private View[] pages = new View[TABS.length];
    // timer page
    private TextView timerState, timerBig, timerSub, timerHistory;
    private final TextView[][] timerCards = new TextView[5][4];
    private Button armBtn;
    // self-test page
    private TextView stServices, stHeader;
    private final TextView[][] stCells = new TextView[Sig.COUNT][6];
    // logs page
    private LinearLayout logList;
    private TextView logStatus;
    // graph page
    private TextView graphMode;
    private final List<Button> chips = new ArrayList<Button>();

    // v0.4 auto-hide tabs + touch lock
    private View topBarView;
    private LinearLayout barLayout;
    private LockIcon lockIcon;
    boolean locked;
    private long lastTouch, lastDown;
    private float downX, downY;
    private boolean swallowGesture;

    private int dp(float v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Hub.start(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        // v0.7: OBD Gauges look - gauges fill the screen, tab bar along the bottom with the selected tab in red
        content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(-1, 0, 1f));
        topBarView = topBar();
        root.addView(topBarView, new LinearLayout.LayoutParams(-1, dp(60)));
        FrameLayout frame = new FrameLayout(this);
        frame.addView(root, new FrameLayout.LayoutParams(-1, -1));
        lockIcon = new LockIcon(this);
        lockIcon.setVisibility(View.GONE);
        FrameLayout.LayoutParams llp = new FrameLayout.LayoutParams(-2, dp(30), Gravity.TOP | Gravity.RIGHT);
        llp.setMargins(0, dp(8), dp(10), 0);
        frame.addView(lockIcon, llp);
        if (Hub.prefs.getBoolean("splash", true)) { splash = buildSplash(); frame.addView(splash, new FrameLayout.LayoutParams(-1, -1)); ui.postDelayed(hideSplash, 2200); }
        setContentView(frame);
        applyTabs();
        int first = T_SET;
        for (int t : Kiosk.order()) if (Kiosk.shown(t)) { first = t; break; }
        showTab(first);
        lastTouch = Kiosk.mode() == Kiosk.HIDDEN ? 0 : System.currentTimeMillis();
    }

    /** ~2 s splash (neutral title card). Tap to skip; Settings turns it off. */
    private View buildSplash() {
        FrameLayout f = new FrameLayout(this);
        f.setBackgroundColor(Color.BLACK);
        android.widget.ImageView img = new android.widget.ImageView(this);
        img.setImageResource(R.drawable.splash);
        img.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
        f.addView(img, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(56), dp(30), 0, 0);
        TextView t1 = text("HU GAUGES", 54, Color.WHITE);
        t1.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        t1.setShadowLayer(18, 0, 0, 0xFF000000);
        col.addView(t1);
        String ver = "0.9";
        try { ver = getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Exception ignored) { }
        TextView t2 = text("v" + ver + "  ·  NEMESIS  ·  no dongle", 20, 0xFFE8262B);
        t2.setShadowLayer(10, 0, 0, 0xFF000000);
        col.addView(t2);
        f.addView(col, new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.LEFT));
        TextView skip = text("tap to skip", 14, 0xAAFFFFFF);
        skip.setPadding(0, 0, 0, dp(14));
        f.addView(skip, new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));
        f.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { hideSplash.run(); } });
        return f;
    }

    private final Runnable hideSplash = new Runnable() { public void run() {
        if (splash != null && splash.getParent() != null) ((ViewGroup) splash.getParent()).removeView(splash);
        splash = null;
    } };

    @Override protected void onStart() { super.onStart(); CarPower.visible(true); }
    @Override protected void onStop() { CarPower.visible(false); super.onStop(); }
    @Override protected void onResume() { super.onResume(); ui.post(tick); }
    @Override protected void onPause() { super.onPause(); ui.removeCallbacks(tick); }

    private int tickN;
    private final Runnable tick = new Runnable() { public void run() {
        tickN++;
        if (tab == T_DASH && dash != null) dash.invalidate();
        if (tab == 1 && graph != null && graph.live) graph.invalidate();
        if (tickN % 3 == 0) refreshSlow();
        kioskTick();
        ui.postDelayed(this, 100);
    } };

    // ---------------- top bar ----------------

    private View topBar() {
        LinearLayout bar = new LinearLayout(this);
        barLayout = bar;
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundDrawable(new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[] {
                new android.graphics.drawable.ColorDrawable(0xFF2A2D33), new android.graphics.drawable.ColorDrawable(0xFF0E0F11) }));
        ((android.graphics.drawable.LayerDrawable) bar.getBackground()).setLayerInset(1, 0, dp(1), 0, 0);
        bar.setPadding(dp(8), 0, dp(8), 0);
        statusText = text("HU GAUGES", 13, 0xFFF2F2F2);
        statusText.setTypeface(Jb4Renderer.font());
        statusText.setLineSpacing(0, 0.95f);
        statusText.setPadding(dp(4), 0, dp(10), 0);
        statusText.setMinWidth(dp(150));
        bar.addView(statusText);
        for (int i = 0; i < TABS.length; i++) {
            final int idx = i;
            Button bt = flatButton(TABS[i], new View.OnClickListener() { public void onClick(View v) { showTab(idx); } });
            bt.setTypeface(Jb4Renderer.font()); bt.setTextSize(12);
            TabIcon ic = new TabIcon(i, dp(24)); tabIcons.add(ic);
            bt.setCompoundDrawables(null, ic, null, null); bt.setCompoundDrawablePadding(dp(2));
            bt.setPadding(dp(10), dp(6), dp(10), dp(4)); bt.setMinWidth(dp(84)); bt.setMinimumWidth(dp(84));
            tabButtons.add(bt);
            bar.addView(bt, new LinearLayout.LayoutParams(-2, -1));
        }
        View spacer = new View(this);
        bar.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));
        dashTools = new LinearLayout(this);
        dashTools.setGravity(Gravity.CENTER_VERTICAL);
        editBtn = pill("Edit", new View.OnClickListener() { public void onClick(View v) { toggleEdit(); } });
        dashTools.addView(editBtn);
        addBtn = pill("+ Gauge", new View.OnClickListener() { public void onClick(View v) { addGauge(0.375f, 0.25f); } });
        addBtn.setVisibility(View.GONE);
        dashTools.addView(addBtn);
        layoutBtn = pill(Layouts.cur().name + " ▾", new View.OnClickListener() { public void onClick(View v) { pickLayout((Button) v); } });
        dashTools.addView(layoutBtn);
        themeBtn = pill("◐", new View.OnClickListener() { public void onClick(View v) { toast("Layout: " + ThemeSwap.manualToggle()); refreshSlow(); } });
        dashTools.addView(themeBtn);
        bar.addView(dashTools);
        recBadge = badge("● REC", WARN);
        recBadge.setMinWidth(dp(92));
        recBadge.setPadding(dp(8), 0, dp(8), 0);
        recBadge.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { toggleRec(); } });
        bar.addView(recBadge);
        demoBadge = badge("DEMO", 0xFFFFB347);
        bar.addView(demoBadge);
        return bar;
    }

    /** Re-lays the tab buttons in the saved order, leaving out hidden tabs (their pages keep running in the background). */
    void applyTabs() {
        if (barLayout == null) return;
        for (Button b : tabButtons) barLayout.removeView(b);
        int at = 1;
        for (int t : Kiosk.order()) {
            if (!Kiosk.shown(t)) continue;
            barLayout.addView(tabButtons.get(t), at++, new LinearLayout.LayoutParams(-2, -1));
        }
    }

    /** Tabs hide and touch locks only on the gauge pages, never on Settings/Self-test, while editing, or with a dialog/menu open. */
    private boolean lockAllowed() {
        return splash == null && tab != T_SET && tab != T_SELF && !(dash != null && dash.editMode) && (!everFocused || hasWindowFocus());
    }

    private boolean everFocused;
    @Override public void onWindowFocusChanged(boolean f) { super.onWindowFocusChanged(f); if (f) everFocused = true; lastTouch = Math.max(lastTouch, System.currentTimeMillis() - (Kiosk.mode() == Kiosk.HIDDEN ? (long) (Kiosk.timeout() * 1000) - 1500 : 0)); }

    private void kioskTick() {
        long now = System.currentTimeMillis();
        int m = Kiosk.mode();
        if (m == Kiosk.SHOWN) { if (locked) unlock(); return; }
        if (!locked) {
            // not allowed here: restart the timer (Always hidden re-hides 1.5 s after it becomes allowed again)
            if (!lockAllowed()) { lastTouch = m == Kiosk.HIDDEN ? Math.max(lastTouch, now - (long) (Kiosk.timeout() * 1000) + 1500) : Math.max(lastTouch, now); return; }
            if (now - lastTouch >= Kiosk.timeout() * 1000) lock();
        } else updateLockIcon();
    }

    void lock() {
        locked = true;
        topBarView.setVisibility(View.GONE);
        updateLockIcon();
    }

    void unlock() {
        locked = false;
        topBarView.setVisibility(View.VISIBLE);
        lockIcon.setVisibility(View.GONE);
        lastTouch = System.currentTimeMillis();
    }

    private void updateLockIcon() {
        boolean rec = recBadge != null && recBadge.getVisibility() == View.VISIBLE && recBadge.getText().toString().startsWith("●");
        lockIcon.set(Kiosk.lockIcon(), rec ? recBadge.getText().toString() : null);
        lockIcon.setVisibility(locked && (Kiosk.lockIcon() || rec) ? View.VISIBLE : View.GONE);
    }

    /** While locked every touch is swallowed; a double-tap anywhere unlocks. Any touch while unlocked restarts the timer. */
    @Override public boolean dispatchTouchEvent(MotionEvent ev) {
        long now = System.currentTimeMillis();
        int act = ev.getActionMasked();
        if (locked) {
            if (act == MotionEvent.ACTION_DOWN) {
                float dx = ev.getX() - downX, dy = ev.getY() - downY;
                if (now - lastDown < 400 && dx * dx + dy * dy < dp(80) * dp(80)) { unlock(); swallowGesture = true; lastDown = 0; return true; }
                lastDown = now; downX = ev.getX(); downY = ev.getY();
            }
            return true;
        }
        lastTouch = now;
        if (swallowGesture) { if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) swallowGesture = false; return true; }
        return super.dispatchTouchEvent(ev);
    }

    private void showTab(int i) {
        if (i == tab) return;
        tab = i;
        for (int k = 0; k < tabButtons.size(); k++) {
            tabButtons.get(k).setTextColor(k == i ? 0xFFFF1E1E : 0xFFE6E6E6);
            tabButtons.get(k).setBackgroundColor(Color.TRANSPARENT);
            tabIcons.get(k).setColor(k == i ? 0xFFFF1E1E : 0xFFE6E6E6);
        }
        if (pages[i] == null) pages[i] = build(i);
        content.removeAllViews();
        content.addView(pages[i], new FrameLayout.LayoutParams(-1, -1));
        dashTools.setVisibility(i == T_DASH ? View.VISIBLE : View.GONE);
        if (i != T_DASH && dash != null && dash.editMode) toggleEdit();
        if (i == T_DYNO && dynoPage != null) dynoPage.reload();
        refreshSlow();
    }

    private View build(int i) {
        switch (i) {
            case 0: return buildDash();
            case 1: return buildGraph();
            case 2: return buildTimer();
            case 3: dynoPage = new DynoPage(this); return dynoPage.root;
            case 4: return buildLogs();
            case 5: return buildSelfTest();
            default: settingsPage = new SettingsPage(this); return settingsPage.root;
        }
    }

    // ---------------- dashboard ----------------

    private View buildDash() {
        dash = new DashboardView(this);
        dash.listener = new DashboardView.Listener() {
            public void onGaugeMenu(Layouts.Gauge g) { gaugeMenu(g); }
            public void onEmptyLongPress(float fx, float fy) { addGauge(fx, fy); }
        };
        return dash;
    }

    private void toggleEdit() {
        dash.setEditMode(!dash.editMode);
        editBtn.setText(dash.editMode ? "Done" : "Edit");
        editBtn.setTextColor(dash.editMode ? OK : Color.WHITE);
        addBtn.setVisibility(dash.editMode ? View.VISIBLE : View.GONE);
    }

    private void addGauge(final float fx, final float fy) {
        pickChannel("Add gauge", new ChannelPick() { public void picked(final int ch) {
            pickStyle(new ChannelPick() { public void picked(int style) {
                float w = style == Layouts.BAR ? 0.125f : 0.25f, h = 0.5f;
                float l = Math.max(0, Math.min(1 - w, DashboardView.snap(fx - w / 2))), t = Math.max(0, Math.min(1 - h, DashboardView.snap(fy - h / 2)));
                Layouts.Gauge ng = new Layouts.Gauge(ch, style, l, t, l + w, t + h);
                if (style == Layouts.JB4_DIAL && ch == Sig.GEAR) { ng.color = Layouts.RED; ng.min = 0; ng.max = 3; }
                Layouts.cur().gauges.add(ng);
                Layouts.save();
                if (!dash.editMode) toggleEdit();
                dash.invalidate();
            } });
        } });
    }

    private void gaugeMenu(final Layouts.Gauge g) {
        String[] items = { "Change signal", "Change style", "Duplicate", "Bring to front", "Remove", "Colour (JB4 styles)" };
        new AlertDialog.Builder(this).setTitle(Sig.NAME[g.ch] + " · " + Layouts.STYLE[g.style]).setItems(items, new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface dlg, int w) {
                if (w == 0) pickChannel("Signal", new ChannelPick() { public void picked(int ch) { g.ch = ch; Layouts.save(); dash.invalidate(); } });
                else if (w == 1) pickStyle(new ChannelPick() { public void picked(int s) { g.style = s; Layouts.save(); dash.invalidate(); } });
                else if (w == 2) {
                    float dx = g.r.right + g.r.width() <= 1 ? g.r.width() : -Math.min(g.r.left, g.r.width());
                    Layouts.Gauge cp = g.copy(); cp.r.offset(dx, 0); Layouts.cur().gauges.add(cp); Layouts.save(); dash.invalidate(); }
                else if (w == 5) pickColour(g);
                else if (w == 3) { Layouts.cur().gauges.remove(g); Layouts.cur().gauges.add(g); Layouts.save(); dash.invalidate(); }
                else { Layouts.cur().gauges.remove(g); Layouts.save(); dash.invalidate(); }
            } }).setNegativeButton("Cancel", null).show();
    }

    private void pickColour(final Layouts.Gauge g) {
        new AlertDialog.Builder(this).setTitle("Colour").setItems(Layouts.COLOR_NAMES, new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface d, int w) { g.color = Layouts.COLORS[w]; Layouts.save(); dash.invalidate(); } }).setNegativeButton("Cancel", null).show();
    }

    interface ChannelPick { void picked(int v); }

    private void pickChannel(String title, final ChannelPick p) {
        // drive mode has no confirmed source on this Stinger head unit yet, so it is not offered (old layouts still draw it)
        final List<Integer> idx = new ArrayList<Integer>();
        List<String> names = new ArrayList<String>();
        for (int i = 0; i < Sig.COUNT; i++) {
            if (i == Sig.DMODE) continue;
            idx.add(i);
            names.add(Sig.NAME[i] + (i == Sig.OUTTEMP ? " (unconfirmed on this Stinger)" : "") + (Hub.ok[i] ? "" : "   (no data yet)"));
        }
        new AlertDialog.Builder(this).setTitle(title).setItems(names.toArray(new String[0]), new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface d, int w) { p.picked(idx.get(w)); } }).setNegativeButton("Cancel", null).show();
    }

    private void pickStyle(final ChannelPick p) {
        new AlertDialog.Builder(this).setTitle("Style").setItems(Layouts.STYLE, new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface d, int w) { p.picked(w); } }).setNegativeButton("Cancel", null).show();
    }

    private void pickLayout(final Button b) {
        final List<String> items = new ArrayList<String>();
        for (Layouts.Layout l : Layouts.all) items.add((l == Layouts.cur() ? "✓ " : "   ") + l.name);
        items.add("+ Save current as new layout…");
        items.add("Rename current layout…");
        items.add("Reset current layout to its preset");
        if (Layouts.all.size() > 1) items.add("Delete current layout");
        new AlertDialog.Builder(this).setTitle("Layouts").setItems(items.toArray(new String[0]), new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface d, int w) {
                int n = Layouts.all.size();
                if (w < n) { Layouts.active = w; Layouts.save(); }
                else if (w == n) ask("New layout name", "My layout", new Answer() { public void got(String s) { Layouts.add(s); b.setText(s + " ▾"); } });
                else if (w == n + 1) ask("Rename layout", Layouts.cur().name, new Answer() { public void got(String s) { Layouts.cur().name = s; Layouts.save(); b.setText(s + " ▾"); } });
                else if (w == n + 2) { if (!Layouts.resetCurrent()) toast("Only the built-in presets (" + join(Layouts.PRESETS) + ") can be reset"); }
                else { Layouts.all.remove(Layouts.active); Layouts.active = 0; Layouts.save(); }
                b.setText(Layouts.cur().name + " ▾");
                dash.invalidate();
            } }).setNegativeButton("Cancel", null).show();
    }

    interface Answer { void got(String s); }

    private void ask(String title, String def, final Answer a) {
        final EditText e = new EditText(this);
        e.setText(def); e.setSelectAllOnFocus(true); e.setTextSize(20);
        new AlertDialog.Builder(this).setTitle(title).setView(e).setPositiveButton("OK", new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface d, int w) { String s = e.getText().toString().trim(); if (s.length() > 0) a.got(s); } })
            .setNegativeButton("Cancel", null).show();
    }

    // ---------------- graph ----------------

    private View buildGraph() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(8), dp(4), dp(8), 0);
        graphMode = text("LIVE", 18, OK);
        graphMode.setTypeface(Typeface.DEFAULT_BOLD);
        graphMode.setPadding(dp(6), 0, dp(12), 0);
        row.addView(graphMode);
        graph = new GraphView(this);
        graph.channels.add(Sig.SPEED); graph.channels.add(Sig.PEDAL); graph.channels.add(Sig.BRAKE); graph.channels.add(Sig.GLONG);
        int[] chipChannels = { Sig.SPEED, Sig.PEDAL, Sig.BRAKE, Sig.GLONG, Sig.GLAT, Sig.STEER, Sig.WHP };
        for (final int ch : chipChannels) {
            final Button bt = pill(Sig.SHORT[ch], null);
            bt.setTag(ch);
            bt.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                Integer c = ch;
                if (graph.channels.contains(c)) graph.channels.remove(c); else if (graph.channels.size() < 6) graph.channels.add(c);
                styleChips(); graph.invalidate(); } });
            chips.add(bt);
            row.addView(bt);
        }
        View sp = new View(this);
        row.addView(sp, new LinearLayout.LayoutParams(0, 1, 1f));
        for (final int s : new int[] { 10, 30, 60, 120 }) {
            row.addView(pill(s + "s", new View.OnClickListener() { public void onClick(View v) {
                graph.live = true; graph.liveSeconds = s; graphMode.setText("LIVE"); graphMode.setTextColor(OK); evShown = -1; graph.invalidate(); } }));
        }
        col.addView(row, new LinearLayout.LayoutParams(-1, dp(58)));
        LinearLayout body = new LinearLayout(this);
        body.addView(graph, new LinearLayout.LayoutParams(0, -1, 1f));
        LinearLayout ev = new LinearLayout(this);
        ev.setOrientation(LinearLayout.VERTICAL);
        ev.setBackgroundDrawable(cardBg());
        ev.setPadding(dp(10), dp(8), dp(10), dp(8));
        evHeader = text("Issue markers", 17, ACCENT);
        evHeader.setTypeface(Typeface.DEFAULT_BOLD);
        ev.addView(evHeader);
        evList = new LinearLayout(this);
        evList.setOrientation(LinearLayout.VERTICAL);
        ScrollView esv = new ScrollView(this);
        esv.addView(evList);
        ev.addView(esv, new LinearLayout.LayoutParams(-1, 0, 1f));
        LinearLayout eb = new LinearLayout(this);
        eb.addView(pill("PNG → USB", new View.OnClickListener() { public void onClick(View v) { exportGraphPng(); } }));
        eb.addView(pill("CSV → USB", new View.OnClickListener() { public void onClick(View v) { exportEventsCsv(); } }));
        ev.addView(eb);
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(dp(360), -1);
        elp.setMargins(dp(6), dp(4), dp(8), dp(8));
        body.addView(ev, elp);
        col.addView(body, new LinearLayout.LayoutParams(-1, 0, 1f));
        styleChips();
        return col;
    }

    private void styleChips() {
        for (Button b : chips) {
            int ch = (Integer) b.getTag();
            int k = graph.channels.indexOf(ch);
            b.setTextColor(k >= 0 ? GraphView.COLORS[k % GraphView.COLORS.length] : DIM);
        }
    }

    void openReplay(File f) {
        try {
            List<float[]> rows = new ArrayList<float[]>();
            BufferedReader r = new BufferedReader(new FileReader(f));
            String[] head = r.readLine().split(",");
            int[] colOf = new int[Sig.COUNT];          // match columns by name (v0.1 logs have fewer)
            for (int c = 0; c < Sig.COUNT; c++) { colOf[c] = -1; for (int k = 1; k < head.length; k++) if (head[k].trim().equals(Sig.CSV[c])) colOf[c] = k; }
            String line;
            while ((line = r.readLine()) != null) {
                String[] p = line.split(",", -1);
                float[] v = new float[Sig.COUNT + 1];
                v[0] = Float.parseFloat(p[0]);
                for (int c = 0; c < Sig.COUNT; c++) { int k = colOf[c]; v[c + 1] = k > 0 && k < p.length && p[k].length() > 0 ? Float.parseFloat(p[k]) : Float.NaN; }
                rows.add(v);
            }
            r.close();
            float[] t = new float[rows.size()];
            float[][] vals = new float[Sig.COUNT][rows.size()];
            for (int i = 0; i < rows.size(); i++) { t[i] = rows.get(i)[0]; for (int c = 0; c < Sig.COUNT; c++) vals[c][i] = rows.get(i)[c + 1]; }
            showTab(1);
            graph.setReplay(t, vals);
            String nm = f.getName().replace(".csv", "");
            graphMode.setText("REPLAY " + (nm.length() > 22 ? nm.substring(0, 22) + "…" : nm));
            graphMode.setTextColor(0xFFFFB347);
            evShown = -1;
        } catch (Exception e) { toast("Could not open log: " + e.getMessage()); }
    }

    private void refreshEvents() {
        if (evList == null) return;
        List<Events.Ev> evs;
        if (graph.live) { synchronized (Events.live) { evs = new ArrayList<Events.Ev>(Events.live); } } else evs = graph.replayEvents;
        if (evs.size() == evShown && graph.live == (evCurrent == Events.live)) return;
        evShown = evs.size();
        evCurrent = evs;
        evHeader.setText("Issue markers (" + evs.size() + ")" + (graph.live ? " · live" : " · this log"));
        evList.removeAllViews();
        if (evs.isEmpty()) evList.addView(text(graph.live ? "None yet. Markers appear here and on the graph during pulls." : "None in this log.", 15, DIM));
        float t0 = graph.live ? 0 : (graph.rt != null && graph.rt.length > 0 ? graph.rt[0] : 0);
        for (int i = evs.size() - 1; i >= 0 && evs.size() - i <= 60; i--) {
            final Events.Ev e = evs.get(i);
            String when = graph.live ? new SimpleDateFormat("h:mm:ss", Locale.US).format(new Date(System.currentTimeMillis() - (long) ((Hub.histT[Hub.histIndex(Hub.histCount - 1)] - e.t) * 1000)))
                    : GraphView.fmtTime(e.t - t0);
            TextView t = text(when + "  " + e.type + "\n" + e.msg, 14, Events.color(e.type));
            t.setPadding(dp(4), dp(6), dp(4), dp(6));
            t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { graph.jumpTo(e.t); } });
            evList.addView(t);
        }
    }

    private void exportGraphPng() {
        try {
            android.graphics.Bitmap b = graph.toBitmap();
            File f = new File(Usb.dir(), "graph_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date()) + ".png");
            java.io.FileOutputStream o = new java.io.FileOutputStream(f); b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, o); o.close(); b.recycle();
            toast("Saved " + f.getPath());
        } catch (Exception e) { toast(e.getMessage()); }
    }

    private void exportEventsCsv() {
        try {
            float t0 = graph.live || graph.rt == null || graph.rt.length == 0 ? 0 : graph.rt[0];
            File f = Events.writeCsv(evCurrent, "markers_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date()) + ".csv", t0);
            toast("Saved " + f.getPath());
        } catch (Exception e) { toast(e.getMessage()); }
    }

    // ---------------- timer ----------------

    private View buildTimer() {
        LinearLayout row = new LinearLayout(this);
        row.setPadding(dp(10), dp(10), dp(10), dp(10));
        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        left.setBackgroundDrawable(cardBg());
        left.setPadding(dp(16), dp(12), dp(16), dp(12));
        timerState = text("", 20, 0xFFFFB347);
        timerState.setTypeface(Typeface.DEFAULT_BOLD);
        left.addView(timerState);
        timerBig = text("0.00 s", 64, Color.WHITE);
        timerBig.setTypeface(Typeface.DEFAULT_BOLD);
        left.addView(timerBig);
        timerSub = text("", 18, DIM);
        left.addView(timerSub);
        LinearLayout btns = new LinearLayout(this);
        btns.setPadding(0, dp(10), 0, 0);
        armBtn = pill("Arm", new View.OnClickListener() { public void onClick(View v) { Hub.perf.arm(); toast("Armed: come to a stop, then launch"); } });
        btns.addView(armBtn);
        final Switch auto = sw("Auto-arm", Hub.perf.autoArm, new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton c, boolean v) { Hub.perf.autoArm = v; Hub.prefs.edit().putBoolean("autoarm", v).commit(); } });
        btns.addView(auto);
        left.addView(btns);
        left.addView(sw("1-ft rollout", Perf.rollout, new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton c, boolean v) { Perf.rollout = v; Hub.prefs.edit().putBoolean("rollout", v).commit(); } }));
        row.addView(left, new LinearLayout.LayoutParams(0, -1, 1.05f));
        LinearLayout mid = new LinearLayout(this);
        mid.setOrientation(LinearLayout.VERTICAL);
        mid.setPadding(dp(10), 0, dp(10), 0);
        String[] names = { "0-60 mph", "0-100 mph", "1/8 mile", "1/4 mile", "60-130 mph" };
        for (int i = 0; i < 5; i++) {
            LinearLayout cardRow = new LinearLayout(this);
            cardRow.setGravity(Gravity.CENTER_VERTICAL);
            cardRow.setBackgroundDrawable(cardBg());
            cardRow.setPadding(dp(14), 0, dp(14), 0);
            TextView n = text(names[i], 18, DIM);
            TextView v = text("—", 21, Color.WHITE); v.setSingleLine(true); v.setTypeface(Typeface.DEFAULT_BOLD);
            TextView b = text("best —", 16, OK); b.setGravity(Gravity.END);
            TextView gp = text("", 14, 0xFF9AB4C8); gp.setGravity(Gravity.END);
            cardRow.addView(n, new LinearLayout.LayoutParams(0, -2, 0.75f));
            cardRow.addView(v, new LinearLayout.LayoutParams(0, -2, 1.7f));
            cardRow.addView(gp, new LinearLayout.LayoutParams(0, -2, 0.75f));
            cardRow.addView(b, new LinearLayout.LayoutParams(0, -2, 0.85f));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, 0, 1f);
            lp.bottomMargin = dp(6);
            mid.addView(cardRow, lp);
            timerCards[i][0] = n; timerCards[i][1] = v; timerCards[i][2] = b; timerCards[i][3] = gp;
        }
        row.addView(mid, new LinearLayout.LayoutParams(0, -1, 1.35f));
        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setBackgroundDrawable(cardBg());
        right.setPadding(dp(14), dp(10), dp(14), dp(10));
        TextView h = text("Recent runs", 18, ACCENT);
        h.setTypeface(Typeface.DEFAULT_BOLD);
        right.addView(h);
        timerHistory = text("", 15, 0xFFB8C4CE);
        timerHistory.setTypeface(Typeface.MONOSPACE);
        ScrollView sv = new ScrollView(this);
        sv.addView(timerHistory);
        right.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
        right.addView(pill("Clear history", new View.OnClickListener() { public void onClick(View v) {
            new AlertDialog.Builder(MainActivity.this).setTitle("Clear all runs?").setPositiveButton("Clear", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) { Hub.perf.clear(); } }).setNegativeButton("Cancel", null).show(); } }));
        row.addView(right, new LinearLayout.LayoutParams(0, -1, 1f));
        return row;
    }

    private static String s2(double v) { return Double.isNaN(v) ? "—" : String.format(Locale.US, "%.2f s", v); }

    private void refreshTimer() {
        Perf p = Hub.perf;
        double mph = Hub.ok[Sig.SPEED] ? Hub.now[Sig.SPEED] : Double.NaN;
        switch (p.state) {
            case ARMED: timerState.setText("ARMED · launch when ready"); timerState.setTextColor(OK); break;
            case RUNNING: timerState.setText("RUNNING"); timerState.setTextColor(WARN); break;
            default: timerState.setText(p.autoArm ? "Come to a full stop to arm" : "Press Arm, then stop"); timerState.setTextColor(0xFFFFB347); break;
        }
        armBtn.setVisibility(p.autoArm ? View.GONE : View.VISIBLE);
        if (p.state == Perf.State.RUNNING) timerBig.setText(String.format(Locale.US, "%.2f s", p.elapsed));
        else if (p.last != null && p.last.type.equals("launch")) timerBig.setText(s2(p.last.zero60));
        int rate = Hub.changesLastSec[Sig.SPEED];
        Perf.Result cur = p.current;
        String splits = cur == null ? "" : "\nsplits: 60 " + s2(cur.zero60) + " · ⅛ " + s2(cur.eighthEt) + " · ¼ " + s2(cur.quarterEt);
        timerSub.setText(String.format(Locale.US, "%s mph · %.0f ft · peak %.0f mph%s\nspeed updates %d/s · ±%.2f s%s\nGPS %s",
                Sig.format(Sig.SPEED, mph), p.distFt, p.peak, p.rollActive ? String.format(Locale.US, " · 60-130 rolling %.1f s", p.rollElapsed) : "",
                rate, rate > 0 ? 0.5 / rate : 0.25, Perf.rollout ? " · 1-ft rollout" : "", Hub.ok[Sig.GPS] ? Sig.format(Sig.GPS, Hub.now[Sig.GPS]) + " mph" : "no fix") + splits);
        Perf.Result last = null, lastRoll = null;
        for (Perf.Result r : p.history) { if (last == null && r.type.equals("launch")) last = r; if (lastRoll == null && r.type.equals("roll")) lastRoll = r; }
        if (p.current != null) last = p.current;
        String[] f = { "z60", "z100", "e", "q", "r" };
        for (int i = 0; i < 5; i++) {
            Perf.Result src = i == 4 ? lastRoll : last;
            String now;
            if (src == null) now = "—";
            else if (i == 2) now = Double.isNaN(src.eighthEt) ? "—" : String.format(Locale.US, "%.2f s @ %.0f mph", src.eighthEt, src.eighthTrap);
            else if (i == 3) now = Double.isNaN(src.quarterEt) ? "—" : String.format(Locale.US, "%.2f s @ %.0f mph", src.quarterEt, src.quarterTrap);
            else now = s2(Perf.get(src, f[i]));
            Perf.Result b = p.best(f[i]);
            double gv = src == null ? Double.NaN : i == 0 ? src.gps60 : i == 3 ? src.gpsQuarter : i == 4 ? src.gps130 : Double.NaN;
            timerCards[i][3].setText(i == 1 || i == 2 ? "" : Double.isNaN(gv) ? "GPS —" : String.format(Locale.US, "GPS %.2f", gv));
            String best = b == null ? "—" : s2(Perf.get(b, f[i]));
            timerCards[i][1].setText(now);
            timerCards[i][2].setText("best " + best);
        }
        StringBuilder sb = new StringBuilder();
        SimpleDateFormat df = new SimpleDateFormat("MM-dd HH:mm", Locale.US);
        for (int i = 0; i < Math.min(30, p.history.size()); i++) {
            Perf.Result r = p.history.get(i);
            sb.append(df.format(new Date(r.at))).append(r.demo ? " demo " : "      ");
            if (r.type.equals("roll")) sb.append("60-130 ").append(s2(r.sixty130));
            else {
                sb.append("0-60 ").append(s2(r.zero60));
                if (!Double.isNaN(r.quarterEt)) sb.append("  ¼ ").append(String.format(Locale.US, "%.2f@%.0f", r.quarterEt, r.quarterTrap));
                else if (!Double.isNaN(r.eighthEt)) sb.append("  ⅛ ").append(String.format(Locale.US, "%.2f@%.0f", r.eighthEt, r.eighthTrap));
            }
            sb.append('\n');
        }
        timerHistory.setText(sb.length() == 0 ? "No runs yet. Stop, then launch." : sb.toString());
        timerHistory.append("\nTimes come from the head unit's speed signal; GPS is a 1 Hz cross-check from the nav GPS. Trap = average speed over the last 66 ft.");
    }

    // ---------------- logs ----------------

    private View buildLogs() {
        LinearLayout row = new LinearLayout(this);
        row.setPadding(dp(10), dp(10), dp(10), dp(10));
        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        left.setBackgroundDrawable(cardBg());
        left.setPadding(dp(16), dp(12), dp(16), dp(12));
        TextView h = text("Logging", 20, ACCENT);
        h.setTypeface(Typeface.DEFAULT_BOLD);
        left.addView(h);
        logStatus = text("", 17, Color.WHITE);
        left.addView(logStatus);
        left.addView(pill("Start / stop logging", new View.OnClickListener() { public void onClick(View v) { toggleRec(); } }));
        left.addView(sw("Auto-log pulls (pedal trigger)", AutoLog.on(), new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton c, boolean v) { AutoLog.setOn(v); } }));
        left.addView(sw("Log whole drives when moving", Hub.autoLog, new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton c, boolean v) { Hub.autoLog = v; Hub.prefs.edit().putBoolean("autolog", v).commit(); } }));
        left.addView(pill("Auto-log settings…", new View.OnClickListener() { public void onClick(View v) { openSettings(SettingsPage.AUTOLOG); } }));
        left.addView(pill("Export all logs + runs to USB", new View.OnClickListener() { public void onClick(View v) {
            try { toast("Saved to " + Hub.logger.exportAll()); } catch (Exception e) { toast(e.getMessage()); } } }));
        TextView note = text("CSV columns: time_s, " + join(Sig.CSV) + ".", 13, DIM);
        note.setPadding(0, dp(10), 0, 0);
        left.addView(note);
        ScrollView lsv = new ScrollView(this);
        lsv.setBackgroundDrawable(cardBg());
        left.setBackgroundDrawable(null);
        lsv.addView(left);
        row.addView(lsv, new LinearLayout.LayoutParams(0, -1, 0.9f));
        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setBackgroundDrawable(cardBg());
        right.setPadding(dp(14), dp(10), dp(14), dp(10));
        TextView h2 = text("Saved logs: drives and pulls (tap to replay with markers)", 18, ACCENT);
        h2.setTypeface(Typeface.DEFAULT_BOLD);
        right.addView(h2);
        logList = new LinearLayout(this);
        logList.setOrientation(LinearLayout.VERTICAL);
        ScrollView sv = new ScrollView(this);
        sv.addView(logList);
        right.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1.3f);
        lp.leftMargin = dp(10);
        row.addView(right, lp);
        refreshLogList();
        return row;
    }

    private void refreshLogList() {
        if (logList == null) return;
        logList.removeAllViews();
        List<File> fs = Hub.logger.files();
        if (fs.isEmpty()) logList.addView(text("No drives logged yet.", 17, DIM));
        for (final File f : fs) {
            boolean pull = f.getName().startsWith("pull_");
            boolean rec = (f.equals(Hub.logger.current()) && Hub.logger.recording()) || f.getName().endsWith("_rec.csv");
            String label = (pull ? "PULL  " : "DRIVE ") + f.getName().replace(".csv", "").replaceFirst("^(drive|pull)[_-]", "") + "    " + Math.max(1, f.length() / 1024) + " KB"
                    + (rec ? "   (recording)" : "");
            Button b = pill(label, new View.OnClickListener() { public void onClick(View v) { openReplay(f); } });
            b.setTextColor(pull ? 0xFFFFC27A : Color.WHITE);
            b.setTextSize(16);
            b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            logList.addView(b, new LinearLayout.LayoutParams(-1, dp(58)));
        }
    }

    private void toggleRec() {
        if (Hub.logger.recording()) { Hub.logger.stop(); toast("Logging stopped"); }
        else { Hub.logger.start(); toast("Logging started"); }
        refreshLogList();
    }

    // ---------------- self-test ----------------

    private View buildSelfTest() {
        LinearLayout row = new LinearLayout(this);
        row.setPadding(dp(10), dp(10), dp(10), dp(10));
        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        left.setBackgroundDrawable(cardBg());
        left.setPadding(dp(14), dp(10), dp(14), dp(10));
        TextView h = text("Car services", 18, ACCENT);
        h.setTypeface(Typeface.DEFAULT_BOLD);
        left.addView(h);
        stServices = text("", 15, Color.WHITE);
        stServices.setTypeface(Typeface.MONOSPACE);
        left.addView(stServices);
        stTheme = text("", 15, 0xFFFFC27A);
        stTheme.setPadding(0, dp(6), 0, 0);
        left.addView(stTheme);
        TextView note = text("Read-only: getter calls plus passive drive-mode and climate listeners; nothing is sent to the car. Move the pedal, brake, wheel and shifter, and change drive modes, to see which signals change.", 14, DIM);
        note.setPadding(0, dp(8), 0, dp(8));
        left.addView(note);
        LinearLayout pills = new LinearLayout(this);
        pills.addView(pill("Signals", new View.OnClickListener() { public void onClick(View v) { showProbe(0); } }));
        pills.addView(pill("Diag probe", new View.OnClickListener() { public void onClick(View v) { showProbe(1); } }));
        pills.addView(pill("BT probe", new View.OnClickListener() { public void onClick(View v) { showProbe(2); } }));
        for (int i = 0; i < pills.getChildCount(); i++) {
            Button pb = (Button) pills.getChildAt(i);
            pb.setTextSize(15); pb.setSingleLine(true); pb.setPadding(dp(10), 0, dp(10), 0); pb.setMinWidth(0); pb.setMinimumWidth(0);
        }
        left.addView(pills);
        left.addView(pill("Save report to USB", new View.OnClickListener() { public void onClick(View v) { saveReport(); } }));
        ScrollView lsv = new ScrollView(this);
        lsv.setBackgroundDrawable(cardBg());
        left.setBackgroundDrawable(null);
        lsv.addView(left);
        row.addView(lsv, new LinearLayout.LayoutParams(0, -1, 0.62f));

        LinearLayout table = new LinearLayout(this);
        table.setOrientation(LinearLayout.VERTICAL);
        table.setBackgroundDrawable(cardBg());
        table.setPadding(dp(12), dp(8), dp(12), dp(8));
        float[] w = { 1.25f, 2.4f, 0.75f, 1f, 1f, 0.9f };
        String[] head = { "Signal", "Source", "Status", "Raw", "Value", "Upd/s" };
        table.addView(tableRow(head, w, null, true));
        for (int c = 0; c < Sig.COUNT; c++) table.addView(tableRow(null, w, stCells[c], false));
        stExtras = text("", 13, 0xFFD0D6DC);
        stExtras.setTypeface(Typeface.MONOSPACE);
        stExtras.setPadding(0, dp(12), 0, 0);
        table.addView(stExtras);
        ScrollView sv = new ScrollView(this);
        sv.addView(table);
        FrameLayout right = new FrameLayout(this);
        right.addView(sv, new FrameLayout.LayoutParams(-1, -1));
        stSignals = sv;
        stProbe = buildProbe();
        right.addView(stProbe, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1.65f);
        lp.leftMargin = dp(10);
        row.addView(right, lp);
        showProbe(probeMode);
        return row;
    }

    private View buildProbe() {
        LinearLayout p = new LinearLayout(this);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setBackgroundDrawable(cardBg());
        p.setPadding(dp(14), dp(8), dp(14), dp(8));
        LinearLayout top = new LinearLayout(this);
        top.setGravity(android.view.Gravity.CENTER_VERTICAL);
        prTitle = text("", 18, ACCENT);
        prTitle.setTypeface(Typeface.DEFAULT_BOLD);
        top.addView(prTitle, new LinearLayout.LayoutParams(0, -2, 1f));
        prRun = pill("Run", new View.OnClickListener() { public void onClick(View v) { runProbe(); } });
        top.addView(prRun);
        top.addView(pill("Save to USB", new View.OnClickListener() { public void onClick(View v) { saveProbe(); } }));
        p.addView(top);
        prSummary = text("", 15, 0xFFFFC27A);
        prSummary.setPadding(0, dp(4), 0, dp(6));
        p.addView(prSummary);
        prBody = text("", 13, 0xFFD0D6DC);
        prBody.setTypeface(Typeface.MONOSPACE);
        ScrollView sv = new ScrollView(this);
        sv.addView(prBody);
        p.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
        return p;
    }

    private void showProbe(int mode) {
        probeMode = mode;
        if (stSignals == null) return;
        stSignals.setVisibility(mode == 0 ? View.VISIBLE : View.GONE);
        stProbe.setVisibility(mode == 0 ? View.GONE : View.VISIBLE);
        refreshProbe();
    }

    private final Runnable probeUpdate = new Runnable() { public void run() { runOnUiThread(new Runnable() { public void run() { refreshProbe(); } }); } };

    private void refreshProbe() {
        if (prTitle == null || probeMode == 0) return;
        if (probeMode == 1) {
            prTitle.setText("Diagnostics probe · read-only");
            prRun.setText(DiagProbe.running ? "Probing…" : "Run probe");
            prSummary.setText(DiagProbe.summary);
            prBody.setText(DiagProbe.report.length() > 0 ? DiagProbe.report.substring(DiagProbe.report.indexOf("\n\n") + 2)
                    : "Looks for any head-unit API that reads or clears engine trouble codes.\n\n"
                    + "It lists the car services and their interface names, the method names on those interfaces, system classes "
                    + "and app components with diagnostic-looking names. It never calls a service method and sends nothing to the car.\n\n"
                    + "Auto-clear is NOT in this version: no public evidence shows the head unit can clear ECU codes. "
                    + "Run this in the car, save the report to USB and send it over so it can be checked.");
        } else {
            prTitle.setText("Bluetooth probe · never pairs or connects");
            prRun.setText(BtProbe.scanning ? BtProbe.phase : "Scan 10 s + 10 s");
            prSummary.setText(BtProbe.verdict(this));
            StringBuilder b = new StringBuilder(BtProbe.status(this));
            b.append("\nLast scan: ").append(BtProbe.lastScan).append('\n');
            synchronized (BtProbe.found) { for (String v : BtProbe.found.values()) b.append("   ").append(v).append('\n'); }
            b.append("\nScan = 10 s classic discovery (finds OBDLink MX+) then 10 s BLE (finds Dragy, ELK-BLEDOM / BanlanX lights). ")
             .append("It does not turn Bluetooth on, pair, connect or make the car discoverable.");
            prBody.setText(b.toString());
        }
    }

    private void runProbe() {
        if (probeMode == 1) { DiagProbe.runAsync(getApplicationContext(), probeUpdate); refreshProbe(); return; }
        if (BtProbe.scanning) return;
        new android.app.AlertDialog.Builder(this)
                .setTitle("Scan for Bluetooth devices?")
                .setMessage("About 20 seconds. A classic scan can briefly stutter Bluetooth audio or delay a wireless CarPlay / Android Auto connection. Nothing is paired or connected.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Scan", new android.content.DialogInterface.OnClickListener() {
                    public void onClick(android.content.DialogInterface d, int w) { BtProbe.scan(getApplicationContext(), probeUpdate); refreshProbe(); }
                }).show();
    }

    private void saveProbe() {
        try {
            String body = (probeMode == 1 ? (DiagProbe.report.length() > 0 ? DiagProbe.report : "Diagnostics probe not run yet.\n") + "\n" : "")
                    + BtProbe.report(this);
            String name = (probeMode == 1 ? "diag-probe_" : "bt-probe_") + new java.text.SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new java.util.Date()) + ".txt";
            toast("Saved " + Usb.write(name, body).getPath());
        } catch (Exception e) { toast(e.getMessage()); }
    }

    private LinearLayout tableRow(String[] texts, float[] w, TextView[] keep, boolean header) {
        LinearLayout r = new LinearLayout(this);
        r.setPadding(0, dp(3), 0, dp(3));
        for (int i = 0; i < w.length; i++) {
            TextView t = text(texts != null ? texts[i] : "", header ? 15 : 16, header ? DIM : Color.WHITE);
            t.setSingleLine(true);
            if (i == 1) t.setTextSize(14);
            r.addView(t, new LinearLayout.LayoutParams(0, -2, w[i]));
            if (keep != null) keep[i] = t;
        }
        return r;
    }

    private void refreshSelfTest() {
        Source s = Hub.source;
        stServices.setText("Source: " + (s == null ? "-" : s.name()) + "\n" + (s == null ? "" : s.services())
                + "\nPolls/s: " + Hub.pollsLastSec + " (target " + Hub.hz + ")"
                + "\nPolling: " + CarPower.state());
        long now = System.currentTimeMillis();
        stTheme.setText(ThemeSwap.status());
        if (stExtras != null) stExtras.setText(Hub.demo ? "Extra readings: not in demo mode." : VehicleSource.extrasText());
        for (int c = 0; c < Sig.COUNT; c++) {
            TextView[] r = stCells[c];
            r[0].setText(Sig.NAME[c]);
            r[1].setText(Hub.via[c] == null ? "not found" : Hub.via[c]);
            r[1].setTextColor(Hub.via[c] == null ? DIM : 0xFFB8C4CE);
            boolean ok = Hub.ok[c];
            boolean stale = ok && Hub.lastChange[c] > 0 && now - Hub.lastChange[c] > 30000;
            r[2].setText(!ok ? (c == Sig.DMODE && BcmDriveMode.registeredAt > 0 ? "WAITING" : "NO DATA") : stale ? (c == Sig.DMODE ? "PUSHED" : "STATIC") : "LIVE");
            r[2].setTextColor(!ok ? WARN : stale ? 0xFFFFB347 : OK);
            double raw = Hub.raw[c];
            r[3].setText(Double.isNaN(raw) ? "—" : trim(raw));
            r[4].setText(Sig.format(c, Hub.now[c]) + " " + Sig.UNIT[c]);
            r[5].setText(ok ? String.valueOf(Hub.changesLastSec[c]) : "—");
        }
    }

    static String trim(double v) {
        if (v == Math.rint(v) && Math.abs(v) < 1e7) return String.valueOf((long) v);
        return String.format(Locale.US, "%.2f", v);
    }

    private void saveReport() {
        // v0.5: the saved file carries the full diagnostics probe, so one file answers everything (probe is read-only)
        if (DiagProbe.ranAt == 0) {
            if (!DiagProbe.running) {
                toast("Running the read-only diagnostics probe first…");
                DiagProbe.runAsync(getApplicationContext(), new Runnable() { public void run() { runOnUiThread(new Runnable() { public void run() { saveReport(); } }); } });
            }
            return;
        }
        StringBuilder b = new StringBuilder("HU Gauges self-test ").append(new Date()).append("\nAndroid ").append(android.os.Build.VERSION.RELEASE)
                .append(" build ").append(android.os.Build.VERSION.INCREMENTAL).append(" model ").append(android.os.Build.MODEL).append('\n')
                .append(Hub.source == null ? "" : Hub.source.services()).append("\nPolling: ").append(CarPower.state()).append("\n\nsignal,source,ok,raw,value,changes_per_s\n");
        for (int c = 0; c < Sig.COUNT; c++)
            b.append(Sig.CSV[c]).append(',').append(Hub.via[c]).append(',').append(Hub.ok[c]).append(',').append(Hub.raw[c]).append(',')
             .append(Hub.now[c]).append(',').append(Hub.changesLastSec[c]).append('\n');
        b.append('\n').append(VehicleSource.extrasText()).append('\n').append(BtProbe.report(this)).append("\n").append(DiagProbe.report).append('\n');
        String[] roots = { "/storage/usb0", "/storage/usb1", "/mnt/media_rw/usb0", android.os.Environment.getExternalStorageDirectory().getPath() };
        for (String r : roots) {
            File d = new File(r);
            if (!d.isDirectory() || !d.canWrite()) continue;
            try {
                File f = new File(d, "HUGauges-selftest.txt");
                FileWriter w = new FileWriter(f); w.write(b.toString()); w.close();
                toast("Saved " + f.getPath()); return;
            } catch (Exception ignored) { }
        }
        toast("No USB drive found");
    }

    // ---------------- settings ----------------

    void openSettings(int section) {
        showTab(T_SET);
        settingsPage.show(section);
    }

    // ---------------- slow refresh ----------------

    private void refreshSlow() {
        boolean rec = Hub.logger.recording(), pull = AutoLog.recording();
        float now = Hub.histCount > 0 ? Hub.histT[Hub.histIndex(Hub.histCount - 1)] : 0;
        if (pull) { recBadge.setText(String.format(Locale.US, "● PULL %.0fs", AutoLog.elapsed(now))); recBadge.setTextColor(WARN); }
        else if (rec) { recBadge.setText("● REC"); recBadge.setTextColor(WARN); }
        else if (AutoLog.on()) { recBadge.setText("◌ AUTO"); recBadge.setTextColor(0xFFB8C4CE); }
        else { recBadge.setText("○ LOG"); recBadge.setTextColor(DIM); }
        demoBadge.setVisibility(Hub.demo ? View.VISIBLE : View.GONE);
        String sline = "HU GAUGES\n" + (Hub.demo ? "DEMO " : "LIVE ") + Hub.hz + "Hz  " + Layouts.cur().name;
        if (!sline.contentEquals(statusText.getText())) statusText.setText(sline);
        String ln = Layouts.cur().name + " ▾";
        if (!ln.contentEquals(layoutBtn.getText())) layoutBtn.setText(ln);
        String th = Layouts.cur().name.equals(Layouts.SPORT) ? "◐ Comfort" : "◐ Sport";
        if (!th.contentEquals(themeBtn.getText())) themeBtn.setText(th);
        themeBtn.setTextColor(ThemeSwap.available && ThemeSwap.enabled() ? 0xFFB8C4CE : 0xFFFFC27A);
        if (tab == T_GRAPH) refreshEvents();
        if (tab == T_TIMER && timerState != null) refreshTimer();
        if (tab == T_DYNO && dynoPage != null) dynoPage.refresh();
        if (tab == T_SELF && stServices != null) { refreshSelfTest(); if (probeMode == 2 && BtProbe.scanning) refreshProbe(); }
        if (tab == T_LOGS && logStatus != null) {
            String st = rec ? "Recording " + Hub.logger.current().getName() + "  ·  " + Hub.logger.rows() + " rows at " + Hub.hz + " Hz" : "Drive log: not recording";
            st += "\nAuto-log: " + (pull ? String.format(Locale.US, "RECORDING pull (%.1f s)", AutoLog.elapsed(now)) : AutoLog.on() ? "waiting for pedal ≥ " + Math.round(AutoLog.v(AutoLog.START)) + " %" : "off")
                    + (AutoLog.lastSaved != null ? "\nLast pull: " + AutoLog.lastSaved : "");
            logStatus.setText(st);
            logStatus.setTextColor(rec || pull ? WARN : Color.WHITE);
            if (tickN % 30 == 0) refreshLogList();
        }
        if (tab == T_SET && settingsPage != null) settingsPage.refresh();
    }

    static String trimN(double v) { return Double.isNaN(v) ? "—" : trim(v); }

    // ---------------- view helpers ----------------

    void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    private static String join(String[] a) { StringBuilder b = new StringBuilder(); for (String s : a) { if (b.length() > 0) b.append(", "); b.append(s); } return b.toString(); }

    private GradientDrawable cardBg() {
        GradientDrawable g = new GradientDrawable();
        g.setColor(CARD); g.setCornerRadius(dp(10));
        return g;
    }

    private LinearLayout card() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setBackgroundDrawable(cardBg());
        l.setPadding(dp(16), dp(10), dp(16), dp(10));
        return l;
    }

    private TextView header(String s) { TextView t = text(s, 19, ACCENT); t.setTypeface(Typeface.DEFAULT_BOLD); t.setPadding(0, 0, 0, dp(6)); return t; }

    private TextView text(String s, float sp, int color) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(sp); t.setTextColor(color);
        return t;
    }

    private TextView badge(String s, int color) {
        TextView t = text(s, 17, color);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(14), 0, dp(14), 0);
        t.setMinHeight(dp(56));
        return t;
    }

    private Button flatButton(String s, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(s); b.setTextSize(18); b.setAllCaps(false); b.setOnClickListener(l);
        b.setBackgroundColor(Color.TRANSPARENT);
        b.setPadding(dp(12), 0, dp(12), 0);
        b.setMinWidth(dp(72)); b.setMinimumWidth(dp(72));
        return b;
    }

    private Button pill(String s, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(s); b.setTextSize(17); b.setAllCaps(false); b.setTextColor(Color.WHITE);
        if (l != null) b.setOnClickListener(l);
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xFF222B36); g.setCornerRadius(dp(8)); g.setStroke(dp(1), 0xFF33404F);
        b.setBackgroundDrawable(g);
        b.setPadding(dp(16), 0, dp(16), 0);
        b.setMinHeight(dp(52)); b.setMinimumHeight(dp(52));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, dp(52));
        lp.setMargins(dp(4), dp(4), dp(4), dp(4));
        b.setLayoutParams(lp);
        return b;
    }

    private Switch sw(String s, boolean on, CompoundButton.OnCheckedChangeListener l) {
        Switch w = new Switch(this);
        w.setText(s); w.setTextSize(18); w.setTextColor(Color.WHITE); w.setChecked(on); w.setOnCheckedChangeListener(l);
        w.setPadding(dp(8), dp(10), dp(8), dp(10));
        w.setMinHeight(dp(56));
        return w;
    }
}
