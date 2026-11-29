package com.nathan.btscanner;

import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothDevice;
import android.content.DialogInterface;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.LinkedHashMap;
import java.util.Map;

public final class MainActivity extends Activity {
    private static final int BG = 0xFF101418, CARD = 0xFF1C232B, ACCENT = 0xFF4FC3F7;
    private static final int OK = 0xFF4CD08A, WARN = 0xFFFFB347, ERR = 0xFFFF6B6B, MUTED = 0xFF8A96A3;

    private final LogStore log = new LogStore();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private ClassicScan classic;
    private BleScan18 ble18;
    private Object ble21; // BleScan21, only constructed if the class exists
    private TextView adapterView, pairedView, foundView, logView, phaseView;
    private LinearLayout pairedBox, foundBox;
    private ScrollView logScroll;
    private final Map<String, BluetoothDevice> known = new LinkedHashMap<String, BluetoothDevice>();
    private final Map<String, String> foundLines = new LinkedHashMap<String, String>();
    private boolean busyTest;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        log.attach(this);
        classic = new ClassicScan(this);
        ble18 = new BleScan18(this);
        setContentView(build());
        log.add("BT Scanner 0.1 started");
        log.add("API " + Build.VERSION.SDK_INT + "  " + Build.MANUFACTURER + " " + Build.MODEL);
        refreshAdapter(true);
    }

    @Override protected void onDestroy() {
        try { if (classic != null) classic.stop(classicListener()); } catch (Throwable ignored) { }
        try { if (ble18 != null) ble18.stop(ble18Listener()); } catch (Throwable ignored) { }
        stopBle21();
        super.onDestroy();
    }

    // ---------- layout ----------

    private View build() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.setPadding(dp(10), dp(8), dp(10), dp(8));

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = text(22, ACCENT, "BT Scanner");
        title.setTypeface(Typeface.DEFAULT_BOLD);
        top.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        phaseView = text(16, WARN, "");
        phaseView.setGravity(Gravity.RIGHT);
        top.addView(phaseView, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.2f));
        root.addView(top);

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setPadding(0, dp(6), 0, dp(6));
        addBtn(buttons, "Refresh", new View.OnClickListener() { public void onClick(View v) { refreshAdapter(true); } });
        addBtn(buttons, "Classic scan", new View.OnClickListener() { public void onClick(View v) { scanClassic(); } });
        addBtn(buttons, "BLE startLeScan", new View.OnClickListener() { public void onClick(View v) { scanBle18(); } });
        addBtn(buttons, "BLE Scanner 21+", new View.OnClickListener() { public void onClick(View v) { scanBle21(); } });
        addBtn(buttons, "Stop scans", new View.OnClickListener() { public void onClick(View v) { stopScans(); } });
        addBtn(buttons, "Export log", new View.OnClickListener() { public void onClick(View v) { exportLog(); } });
        root.addView(buttons);

        LinearLayout mid = new LinearLayout(this);
        mid.setOrientation(LinearLayout.HORIZONTAL);
        mid.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.15f));

        LinearLayout left = column();
        left.addView(section("Adapter"));
        adapterView = text(15, Color.WHITE);
        adapterView.setTypeface(Typeface.MONOSPACE);
        left.addView(cardScroll(adapterView), lp(1f));

        LinearLayout midCol = column();
        midCol.setPadding(dp(10), 0, dp(10), 0);
        midCol.addView(section("Paired devices  (tap to test)"));
        pairedBox = column();
        pairedView = text(15, MUTED, "None yet.");
        pairedBox.addView(pairedView);
        midCol.addView(cardScroll(pairedBox), lp(1f));

        LinearLayout right = column();
        right.addView(section("Discovered  (tap to test)"));
        foundBox = column();
        foundView = text(15, MUTED, "No scan yet.");
        foundBox.addView(foundView);
        right.addView(cardScroll(foundBox), lp(1f));

        mid.addView(left, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.05f));
        mid.addView(midCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        mid.addView(right, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        root.addView(mid);

        LinearLayout logHead = new LinearLayout(this);
        logHead.setOrientation(LinearLayout.HORIZONTAL);
        logHead.setGravity(Gravity.CENTER_VERTICAL);
        logHead.addView(section("Log"), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button clear = button("Clear log", new View.OnClickListener() {
            public void onClick(View v) { log.clear(); log.add("Log cleared"); refreshLog(); }
        });
        logHead.addView(clear);
        root.addView(logHead);

        logView = text(14, 0xFFD0D6DC);
        logView.setTypeface(Typeface.MONOSPACE);
        logScroll = new ScrollView(this);
        LinearLayout logCard = column();
        logCard.setBackgroundColor(CARD);
        logCard.setPadding(dp(10), dp(8), dp(10), dp(8));
        logCard.addView(logView);
        logScroll.addView(logCard);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 0.85f);
        llp.topMargin = dp(2);
        root.addView(logScroll, llp);
        return root;
    }

    private void addBtn(LinearLayout row, String label, View.OnClickListener l) {
        Button b = button(label, l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.rightMargin = dp(6);
        row.addView(b, lp);
    }

    // ---------- adapter + lists ----------

    private void refreshAdapter(boolean logIt) {
        String report = AdapterInfo.report(this);
        adapterView.setText(report.trim());
        rebuildPaired();
        if (logIt) {
            for (String line : report.split("\n")) if (line.length() > 0) log.add(line);
            refreshLog();
        }
    }

    private void rebuildPaired() {
        pairedBox.removeAllViews();
        android.bluetooth.BluetoothAdapter a = AdapterInfo.adapter(this);
        if (a == null) {
            pairedBox.addView(text(15, ERR, "No Bluetooth adapter available to apps."));
            return;
        }
        java.util.Set<BluetoothDevice> bonded;
        try { bonded = a.getBondedDevices(); }
        catch (Throwable t) {
            pairedBox.addView(text(15, ERR, "Paired list blocked: " + AdapterInfo.err(t)));
            return;
        }
        if (bonded == null || bonded.isEmpty()) {
            pairedBox.addView(text(15, MUTED, "No paired devices."));
            return;
        }
        for (BluetoothDevice d : bonded) {
            known.put(Devices.address(d), d);
            pairedBox.addView(deviceRow(d, Devices.line(d, 0, false), false));
        }
    }

    private void rebuildFound() {
        foundBox.removeAllViews();
        if (foundLines.isEmpty()) {
            foundBox.addView(text(15, MUTED, "No devices found yet."));
            return;
        }
        for (Map.Entry<String, String> e : foundLines.entrySet()) {
            BluetoothDevice d = known.get(e.getKey());
            if (d != null) foundBox.addView(deviceRow(d, e.getValue(), true));
            else foundBox.addView(text(15, Color.WHITE, e.getValue()));
        }
    }

    private View deviceRow(final BluetoothDevice d, String line, boolean discovered) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
        b.setTextSize(15);
        b.setTextColor(Color.WHITE);
        b.setBackgroundColor(discovered ? 0xFF243044 : 0xFF222A33);
        b.setMinHeight(dp(56));
        b.setPadding(dp(12), dp(8), dp(12), dp(8));
        b.setText(line);
        b.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { pickTest(d); }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(6);
        b.setLayoutParams(lp);
        return b;
    }

    private void pickTest(final BluetoothDevice d) {
        final String addr = Devices.address(d);
        final String title = Devices.name(d) + "  " + addr;
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setItems(new CharSequence[] { "Test SPP connect (ATZ / ATI / ATRV)", "Test GATT connect (list services)", "Cancel" },
                        new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface dialog, int which) {
                                if (which == 0) testSpp(d, addr);
                                else if (which == 1) testGatt(d, addr);
                            }
                        })
                .show();
    }

    // ---------- scans ----------

    private void scanClassic() {
        stopScans();
        foundLines.clear();
        rebuildFound();
        log.add("=== Classic discovery (startDiscovery) ===");
        phase("Classic scan…");
        refreshLog();
        classic.start(classicListener());
    }

    private ClassicScan.Listener classicListener() {
        return new ClassicScan.Listener() {
            public void onPhase(String phase) { log.add(phase); phase(phase); refreshLog(); }
            public void onFound(BluetoothDevice d, int rssi, String line) {
                known.put(Devices.address(d), d);
                foundLines.put(Devices.address(d), line);
                log.add("FOUND  " + line);
                rebuildFound();
                refreshLog();
            }
            public void onDone(boolean started, boolean finished, boolean refused, String reason) {
                String msg = "Classic scan done. startDiscovery "
                        + (refused ? "REFUSED" : "accepted")
                        + ", ACTION_DISCOVERY_STARTED=" + started
                        + ", FINISHED=" + finished
                        + ", devices=" + foundLines.size()
                        + "  (" + reason + ")";
                log.add(msg);
                phase(refused ? "Classic scan refused" : "Classic scan done");
                refreshLog();
            }
        };
    }

    private void scanBle18() {
        stopScans();
        log.add("=== BLE startLeScan (API 18) ===");
        phase("BLE startLeScan…");
        refreshLog();
        ble18.start(ble18Listener());
    }

    private BleScan18.Listener ble18Listener() {
        return new BleScan18.Listener() {
            public void onPhase(String phase) { log.add(phase); phase(phase); refreshLog(); }
            public void onFound(BluetoothDevice d, int rssi, String line) {
                known.put(Devices.address(d), d);
                if (!foundLines.containsKey(Devices.address(d))) foundLines.put(Devices.address(d), line);
                else foundLines.put(Devices.address(d), line);
                log.add("LE  " + line);
                rebuildFound();
                refreshLog();
            }
            public void onDone(boolean started, int tries, String detail) {
                log.add("startLeScan done. started=" + started + " tries=" + tries + "  " + detail
                        + "  devices in list=" + foundLines.size());
                phase(started ? "startLeScan done" : "startLeScan refused");
                refreshLog();
            }
        };
    }

    private void scanBle21() {
        stopScans();
        log.add("=== BLE BluetoothLeScanner (API 21+) ===");
        if (!hasLeScannerClass()) {
            String msg = "BluetoothLeScanner class is NOT present on this runtime (API "
                    + Build.VERSION.SDK_INT + "). This path is skipped; use startLeScan on API 18-20.";
            log.add(msg);
            phase("BLE Scanner 21+ not present");
            refreshLog();
            return;
        }
        try {
            Class<?> bridge = Class.forName("com.nathan.btscanner.Ble21Bridge");
            if (ble21 == null) ble21 = bridge.getMethod("create", android.content.Context.class).invoke(null, this);
            phase("BLE Scanner 21+…");
            refreshLog();
            ScanHooks hooks = new ScanHooks() {
                public void onPhase(String phase) { log.add(phase); phase(phase); refreshLog(); }
                public void onFound(BluetoothDevice d, int rssi, String line) {
                    known.put(Devices.address(d), d);
                    foundLines.put(Devices.address(d), line);
                    log.add("LE21  " + line);
                    rebuildFound();
                    refreshLog();
                }
                public void onDone(boolean started, String detail) {
                    log.add("BluetoothLeScanner done. started=" + started + "  " + detail
                            + "  devices in list=" + foundLines.size());
                    phase(started ? "BLE Scanner 21+ done" : "BLE Scanner 21+ failed");
                    refreshLog();
                }
            };
            bridge.getMethod("start", Object.class, ScanHooks.class).invoke(null, ble21, hooks);
        } catch (Throwable t) {
            log.add("BluetoothLeScanner could not be started: " + AdapterInfo.err(t));
            phase("BLE Scanner 21+ failed to load");
            refreshLog();
        }
    }

    private static boolean hasLeScannerClass() {
        try {
            Class.forName("android.bluetooth.le.BluetoothLeScanner");
            return true;
        } catch (Throwable t) { return false; }
    }

    private void stopBle21() {
        if (ble21 == null) return;
        try {
            Class.forName("com.nathan.btscanner.Ble21Bridge")
                    .getMethod("stop", Object.class).invoke(null, ble21);
        } catch (Throwable ignored) { }
    }

    private void stopScans() {
        try { if (classic != null && classic.running()) classic.stop(classicListener()); } catch (Throwable ignored) { }
        try { if (ble18 != null && ble18.running()) ble18.stop(ble18Listener()); } catch (Throwable ignored) { }
        stopBle21();
    }

    // ---------- connect tests ----------

    private void testSpp(BluetoothDevice d, String addr) {
        if (busyTest) { toast("A connect test is already running"); return; }
        busyTest = true;
        stopScans();
        log.add("=== Test SPP connect  " + Devices.name(d) + "  " + addr + " ===");
        phase("SPP connecting…");
        refreshLog();
        SppTest.run(this, addr, new SppTest.Listener() {
            public void onLine(final String line) {
                ui.post(new Runnable() { public void run() { log.add(line); refreshLog(); } });
            }
            public void onDone(final boolean ok, final String summary) {
                ui.post(new Runnable() { public void run() {
                    busyTest = false;
                    log.add(summary);
                    phase(ok ? "SPP OK" : "SPP failed");
                    refreshLog();
                    new AlertDialog.Builder(MainActivity.this)
                            .setTitle(ok ? "SPP connected" : "SPP failed")
                            .setMessage(summary)
                            .setPositiveButton("OK", null)
                            .show();
                } });
            }
        });
    }

    private void testGatt(BluetoothDevice d, String addr) {
        if (busyTest) { toast("A connect test is already running"); return; }
        busyTest = true;
        stopScans();
        log.add("=== Test GATT connect  " + Devices.name(d) + "  " + addr + " ===");
        phase("GATT connecting…");
        refreshLog();
        GattTest.run(this, addr, new GattTest.Listener() {
            public void onLine(final String line) {
                ui.post(new Runnable() { public void run() { log.add(line); refreshLog(); } });
            }
            public void onDone(final boolean ok, final String summary) {
                ui.post(new Runnable() { public void run() {
                    busyTest = false;
                    log.add(summary);
                    phase(ok ? "GATT OK" : "GATT failed");
                    refreshLog();
                    new AlertDialog.Builder(MainActivity.this)
                            .setTitle(ok ? "GATT connected" : "GATT failed")
                            .setMessage(summary)
                            .setPositiveButton("OK", null)
                            .show();
                } });
            }
        });
    }

    // ---------- export ----------

    private void exportLog() {
        try {
            File f = log.writeExport(this);
            log.add("Exported log to " + f.getAbsolutePath());
            String extra = "";
            try {
                File usb = Usb.copyToStick(f);
                extra = "\nAlso copied to USB: " + usb.getAbsolutePath();
                log.add("Copied to USB: " + usb.getAbsolutePath());
            } catch (Exception e) {
                extra = "\nUSB copy skipped: " + e.getMessage();
                log.add("USB copy skipped: " + e.getMessage());
            }
            refreshLog();
            new AlertDialog.Builder(this)
                    .setTitle("Log exported")
                    .setMessage(f.getAbsolutePath() + extra)
                    .setPositiveButton("OK", null)
                    .show();
        } catch (Exception e) {
            log.add("Export failed: " + AdapterInfo.err(e));
            refreshLog();
            toast("Export failed: " + e.getMessage());
        }
    }

    // ---------- helpers ----------

    private void phase(String s) { phaseView.setText(s == null ? "" : s); }

    private void refreshLog() {
        logView.setText(log.text());
        logScroll.post(new Runnable() {
            public void run() { logScroll.fullScroll(View.FOCUS_DOWN); }
        });
    }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }
    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private LinearLayout.LayoutParams lp(float w) {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, w);
    }

    private View cardScroll(View inner) {
        ScrollView s = new ScrollView(this);
        LinearLayout card = column();
        card.setBackgroundColor(CARD);
        card.setPadding(dp(10), dp(8), dp(10), dp(8));
        card.addView(inner);
        s.addView(card, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        s.setLayoutParams(lp);
        return s;
    }

    private TextView section(String s) {
        TextView t = text(16, ACCENT, s);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(0, dp(2), 0, dp(4));
        return t;
    }

    private TextView text(int sp, int color) { return text(sp, color, ""); }
    private TextView text(int sp, int color, String s) {
        TextView t = new TextView(this);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setText(s);
        t.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return t;
    }

    private Button button(String s, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(s);
        b.setTextSize(16);
        b.setAllCaps(false);
        b.setOnClickListener(l);
        b.setMinHeight(dp(56));
        b.setPadding(dp(8), dp(4), dp(8), dp(4));
        return b;
    }
}
