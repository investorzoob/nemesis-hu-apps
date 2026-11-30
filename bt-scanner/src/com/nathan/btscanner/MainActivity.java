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
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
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
    private Pairing pairing;
    private WifiAp wifiAp;
    private EditText pinField, ssidField, passField;
    private TextView adapterView, pairedView, foundView, logView, phaseView, apStatus;
    private AlertDialog passkeyDialog;
    private LinearLayout pairedBox, foundBox;
    private ScrollView logScroll;
    private final Map<String, BluetoothDevice> known = new LinkedHashMap<String, BluetoothDevice>();
    private final Map<String, String> foundLines = new LinkedHashMap<String, String>();
    private final Map<String, Integer> foundRssi = new LinkedHashMap<String, Integer>();
    private final Map<String, Boolean> foundLeHint = new LinkedHashMap<String, Boolean>();
    private boolean busyTest;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        log.attach(this);
        classic = new ClassicScan(this);
        ble18 = new BleScan18(this);
        pairing = new Pairing(this);
        pairing.setListener(pairingListener());
        wifiAp = new WifiAp(this);
        wifiAp.setListener(wifiListener());
        setContentView(build());
        pairing.start();
        wifiAp.start();
        log.add("BT Scanner 0.3 started");
        log.add("API " + Build.VERSION.SDK_INT + "  " + Build.MANUFACTURER + " " + Build.MODEL);
        log.add("=== Process / privileges ===");
        for (String line : Privilege.report(this).split("\n")) if (line.length() > 0) log.add(line);
        log.add("=== Wi-Fi / AP (short) ===");
        log.add(wifiAp.shortStatus());
        if (apStatus != null) apStatus.setText(wifiAp.shortStatus());
        refreshAdapter(true);
        refreshLog();
    }

    @Override protected void onDestroy() {
        try { if (classic != null) classic.stop(classicListener()); } catch (Throwable ignored) { }
        try { if (ble18 != null) ble18.stop(ble18Listener()); } catch (Throwable ignored) { }
        stopBle21();
        try { if (pairing != null) pairing.stop(); } catch (Throwable ignored) { }
        try { if (wifiAp != null) wifiAp.stop(); } catch (Throwable ignored) { }
        dismissPasskey();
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
        TextView title = text(22, ACCENT, "BT Scanner 0.3");
        title.setTypeface(Typeface.DEFAULT_BOLD);
        top.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        phaseView = text(16, WARN, "");
        phaseView.setGravity(Gravity.RIGHT);
        top.addView(phaseView, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.2f));
        root.addView(top);

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setPadding(0, dp(6), 0, dp(4));
        addBtn(buttons, "Refresh", new View.OnClickListener() { public void onClick(View v) { refreshAdapter(true); } });
        addBtn(buttons, "Classic scan", new View.OnClickListener() { public void onClick(View v) { scanClassic(); } });
        addBtn(buttons, "BLE startLeScan", new View.OnClickListener() { public void onClick(View v) { scanBle18(); } });
        addBtn(buttons, "BLE Scanner 21+", new View.OnClickListener() { public void onClick(View v) { scanBle21(); } });
        addBtn(buttons, "Stop scans", new View.OnClickListener() { public void onClick(View v) { stopScans(); } });
        addBtn(buttons, "Export log", new View.OnClickListener() { public void onClick(View v) { exportLog(); } });
        root.addView(buttons);

        LinearLayout pinRow = new LinearLayout(this);
        pinRow.setOrientation(LinearLayout.HORIZONTAL);
        pinRow.setGravity(Gravity.CENTER_VERTICAL);
        pinRow.setPadding(0, 0, 0, dp(6));
        TextView pinLabel = text(16, Color.WHITE, "Pairing PIN");
        pinLabel.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        pinLabel.setPadding(0, 0, dp(10), 0);
        pinRow.addView(pinLabel);
        pinField = new EditText(this);
        pinField.setText(Pairing.DEFAULT_PIN);
        pinField.setHint("1234");
        pinField.setHintTextColor(MUTED);
        pinField.setTextColor(Color.WHITE);
        pinField.setTextSize(18);
        pinField.setSingleLine(true);
        pinField.setInputType(InputType.TYPE_CLASS_NUMBER);
        pinField.setBackgroundColor(0xFF2A3340);
        pinField.setPadding(dp(10), dp(8), dp(10), dp(8));
        pinField.setMinWidth(dp(140));
        pinField.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int st, int c, int a) { }
            public void onTextChanged(CharSequence s, int st, int b, int c) { }
            public void afterTextChanged(Editable s) {
                if (pairing != null) pairing.setPin(s == null ? "" : s.toString());
            }
        });
        LinearLayout.LayoutParams pinLp = new LinearLayout.LayoutParams(dp(160), ViewGroup.LayoutParams.WRAP_CONTENT);
        pinRow.addView(pinField, pinLp);
        TextView pinHint = text(14, MUTED, "  Used when you tap Pair. OBDLink MX+ default is 1234.");
        pinHint.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        pinRow.addView(pinHint);
        root.addView(pinRow);

        LinearLayout apRow = new LinearLayout(this);
        apRow.setOrientation(LinearLayout.HORIZONTAL);
        apRow.setGravity(Gravity.CENTER_VERTICAL);
        apRow.setPadding(0, 0, 0, dp(2));
        TextView apLabel = text(16, Color.WHITE, "Hotspot");
        apLabel.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        apLabel.setPadding(0, 0, dp(10), 0);
        apRow.addView(apLabel);
        ssidField = field(WifiAp.DEFAULT_SSID, "SSID", InputType.TYPE_CLASS_TEXT);
        apRow.addView(ssidField, new LinearLayout.LayoutParams(dp(200), ViewGroup.LayoutParams.WRAP_CONTENT));
        passField = field(WifiAp.DEFAULT_PASS, "password (8+ or empty)", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        LinearLayout.LayoutParams passLp = new LinearLayout.LayoutParams(dp(220), ViewGroup.LayoutParams.WRAP_CONTENT);
        passLp.leftMargin = dp(8);
        apRow.addView(passField, passLp);
        Button startAp = button("Start AP", new View.OnClickListener() {
            public void onClick(View v) {
                wifiAp.setEnabled(ssidField.getText().toString(), passField.getText().toString(), true);
                phase("Starting hotspot…");
            }
        });
        Button stopAp = button("Stop AP", new View.OnClickListener() {
            public void onClick(View v) {
                wifiAp.setEnabled("", "", false);
                phase("Stopping hotspot…");
            }
        });
        Button wifiRpt = button("Wi-Fi report", new View.OnClickListener() {
            public void onClick(View v) { logWifiReport(); }
        });
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.leftMargin = dp(8);
        apRow.addView(startAp, blp);
        apRow.addView(stopAp, blp);
        apRow.addView(wifiRpt, blp);
        root.addView(apRow);
        apStatus = text(14, MUTED, "Wi-Fi AP: (not read yet)");
        apStatus.setPadding(0, 0, 0, dp(4));
        root.addView(apStatus);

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
        right.addView(section("Discovered  (tap to test, or Pair)"));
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
            if (d != null) {
                int rssi = foundRssi.containsKey(e.getKey()) ? foundRssi.get(e.getKey()).intValue() : 0;
                boolean le = foundLeHint.containsKey(e.getKey()) && foundLeHint.get(e.getKey()).booleanValue();
                foundBox.addView(deviceRow(d, Devices.line(d, rssi, le), true));
            } else {
                foundBox.addView(text(15, Color.WHITE, e.getValue()));
            }
        }
    }

    private View deviceRow(final BluetoothDevice d, String line, boolean discovered) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowLp.bottomMargin = dp(6);
        row.setLayoutParams(rowLp);

        Button b = new Button(this);
        b.setAllCaps(false);
        b.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
        b.setTextSize(15);
        b.setTextColor(Color.WHITE);
        b.setBackgroundColor(discovered ? 0xFF243044 : 0xFF222A33);
        b.setMinHeight(dp(56));
        b.setPadding(dp(12), dp(8), dp(8), dp(8));
        b.setText(line);
        b.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { pickTest(d); }
        });
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        bLp.rightMargin = dp(6);
        row.addView(b, bLp);

        boolean bonded = Devices.isBonded(d);
        boolean bonding = Devices.bondState(d) == BluetoothDevice.BOND_BONDING;
        Button pair = new Button(this);
        pair.setAllCaps(false);
        pair.setTextSize(15);
        pair.setText(bonding ? "Bonding…" : (bonded ? "Re-pair" : "Pair"));
        pair.setTextColor(bonded ? OK : Color.WHITE);
        pair.setMinHeight(dp(56));
        pair.setMinWidth(dp(96));
        pair.setEnabled(!bonding);
        pair.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { startPair(d); }
        });
        row.addView(pair, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return row;
    }

    private void pickTest(final BluetoothDevice d) {
        final String addr = Devices.address(d);
        final String title = Devices.name(d) + "  " + addr;
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setItems(new CharSequence[] {
                        "Test SPP connect (ATZ / ATI / ATRV)",
                        "Test GATT connect (list services)",
                        Devices.isBonded(d) ? "Re-pair (createBond)" : "Pair (createBond)",
                        "Cancel" },
                        new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface dialog, int which) {
                                if (which == 0) testSpp(d, addr);
                                else if (which == 1) testGatt(d, addr);
                                else if (which == 2) startPair(d);
                            }
                        })
                .show();
    }

    private void startPair(final BluetoothDevice d) {
        if (busyTest) { toast("A connect test is already running"); return; }
        if (pairing != null && pinField != null) pairing.setPin(pinField.getText().toString());
        if (Devices.isLeOnly(d)) {
            new AlertDialog.Builder(this)
                    .setTitle("LE-only address")
                    .setMessage(Devices.describe(d)
                            + "\n\nThis looks like a Bluetooth Low Energy address. createBond may still be attempted, but classic SPP will almost certainly fail on it.")
                    .setPositiveButton("Pair anyway", new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface dialog, int which) { doPair(d); }
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
            return;
        }
        doPair(d);
    }

    private void doPair(BluetoothDevice d) {
        stopScans();
        phase("Pairing…");
        refreshLog();
        pairing.pair(d);
    }

    private Pairing.Listener pairingListener() {
        return new Pairing.Listener() {
            public void onLine(final String line) {
                ui.post(new Runnable() { public void run() { log.add(line); refreshLog(); } });
            }
            public void onBondChanged() {
                ui.post(new Runnable() { public void run() {
                    refreshAdapter(false);
                    rebuildFound();
                } });
            }
            public void onPasskey(final BluetoothDevice device, final int key, final String variant) {
                // Already on the main thread (pairing broadcast). Show immediately.
                showPasskey(device, key, variant);
            }
            public void onBonded(final BluetoothDevice device, final boolean initiatedHere) {
                ui.post(new Runnable() { public void run() {
                    dismissPasskey();
                    log.add("Pairing result: BONDED  " + (device == null ? "" : Devices.describe(device)));
                    phase("Bonded");
                    refreshAdapter(false);
                    rebuildFound();
                    refreshLog();
                    if (!initiatedHere || device == null) return;
                    if (Devices.isLeOnly(device)) {
                        toast("Bonded, but this address is LE-only — SPP is unlikely to work");
                        return;
                    }
                    new AlertDialog.Builder(MainActivity.this)
                            .setTitle("Bonded")
                            .setMessage("Bonded to " + Devices.describe(device) + "\n\nTest SPP connect now?")
                            .setPositiveButton("Test SPP", new DialogInterface.OnClickListener() {
                                public void onClick(DialogInterface dialog, int which) {
                                    testSpp(device, Devices.address(device));
                                }
                            })
                            .setNegativeButton("Not now", null)
                            .show();
                } });
            }
            public void onBondFailed(final BluetoothDevice device, final String reason) {
                ui.post(new Runnable() { public void run() {
                    dismissPasskey();
                    log.add("Pairing result: FAILED  "
                            + (device == null ? "" : Devices.describe(device) + "  ")
                            + reason);
                    phase("Pairing failed");
                    refreshAdapter(false);
                    rebuildFound();
                    refreshLog();
                    new AlertDialog.Builder(MainActivity.this)
                            .setTitle("Pairing failed")
                            .setMessage(reason)
                            .setPositiveButton("OK", null)
                            .show();
                } });
            }
        };
    }

    // ---------- scans ----------

    private void scanClassic() {
        stopScans();
        foundLines.clear();
        foundRssi.clear();
        foundLeHint.clear();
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
                String addr = Devices.address(d);
                known.put(addr, d);
                foundLines.put(addr, line);
                foundRssi.put(addr, Integer.valueOf(rssi));
                foundLeHint.put(addr, Boolean.FALSE);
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
                String addr = Devices.address(d);
                known.put(addr, d);
                foundLines.put(addr, line);
                foundRssi.put(addr, Integer.valueOf(rssi));
                foundLeHint.put(addr, Boolean.TRUE);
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
        phase("BLE Scanner 21+…");
        refreshLog();
        if (!hasLeScannerClass()) {
            log.add("BluetoothLeScanner class is NOT present on this runtime (API "
                    + Build.VERSION.SDK_INT + "). This path is skipped; use startLeScan on API 18-20.");
            phase("BLE Scanner 21+ not present");
            refreshLog();
            return;
        }
        try {
            Class<?> bridge = Class.forName("com.nathan.btscanner.Ble21Bridge");
            if (ble21 == null) ble21 = bridge.getMethod("create", android.content.Context.class).invoke(null, this);
            ScanHooks hooks = new ScanHooks() {
                public void onPhase(String phase) { log.add(phase); phase(phase); refreshLog(); }
                public void onFound(BluetoothDevice d, int rssi, String line) {
                    String addr = Devices.address(d);
                    known.put(addr, d);
                    foundLines.put(addr, line);
                    foundRssi.put(addr, Integer.valueOf(rssi));
                    foundLeHint.put(addr, Boolean.TRUE);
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

    private void testSpp(final BluetoothDevice d, final String addr) {
        if (busyTest) { toast("A connect test is already running"); return; }
        String warn = null;
        if (Devices.isLeOnly(d)) {
            warn = Devices.describe(d)
                    + " looks like a BLE-only address. SPP uses classic RFCOMM, so this test is almost certain to fail.\n\nProceed anyway?";
        } else if (!Devices.isBonded(d)) {
            warn = Devices.describe(d)
                    + " is not paired. On this head unit, SPP is likely to fail until you Pair it first (PIN defaults to 1234).\n\nPair first, or proceed with SPP anyway?";
        }
        if (warn != null) {
            final boolean unbonded = !Devices.isBonded(d) && !Devices.isLeOnly(d);
            AlertDialog.Builder b = new AlertDialog.Builder(this)
                    .setTitle(Devices.isLeOnly(d) ? "LE-only address" : "Not paired")
                    .setMessage(warn)
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Proceed anyway", new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface dialog, int which) { startSpp(d, addr); }
                    });
            if (unbonded) {
                b.setNeutralButton("Pair first", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) { startPair(d); }
                });
            }
            b.show();
            return;
        }
        startSpp(d, addr);
    }

    private void startSpp(BluetoothDevice d, String addr) {
        if (busyTest) { toast("A connect test is already running"); return; }
        busyTest = true;
        stopScans();
        log.add("=== Test SPP connect  " + Devices.describe(d) + " ===");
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
        log.add("=== Test GATT connect  " + Devices.describe(d) + " ===");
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

    // ---------- wifi + passkey ----------

    private WifiAp.Listener wifiListener() {
        return new WifiAp.Listener() {
            public void onLine(String line) { log.add(line); refreshLog(); }
            public void onStatus(String status) {
                if (apStatus != null) apStatus.setText(status);
            }
            public void onDone(boolean ok, String summary) {
                phase(ok ? "Hotspot OK" : "Hotspot failed");
                if (apStatus != null) apStatus.setText(summary);
                toast(summary);
            }
        };
    }

    private void logWifiReport() {
        log.add("=== Wi-Fi / AP report ===");
        String r = wifiAp.report();
        for (String line : r.split("\n")) log.add(line);
        if (apStatus != null) apStatus.setText(wifiAp.shortStatus());
        refreshLog();
        toast("Wi-Fi report written to the log");
    }

    private void showPasskey(BluetoothDevice device, int key, String variant) {
        String code = Pairing.formatPasskey(key);
        String who = device == null ? "(unknown device)" : Devices.describe(device);
        log.add("Showing passkey confirm UI: " + code + "  variant=" + variant + "  " + who);
        refreshLog();
        phase("Confirm " + code);
        dismissPasskey();
        TextView tv = new TextView(this);
        tv.setText("This device wants to pair using numeric confirmation:\n\n"
                + who + "\n\nConfirm this code:\n");
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(18);
        tv.setPadding(dp(16), dp(12), dp(16), dp(4));
        TextView big = new TextView(this);
        big.setText(key >= 0 ? code : "(no key in the request)");
        big.setTextColor(ACCENT);
        big.setTextSize(48);
        big.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        big.setGravity(Gravity.CENTER);
        big.setPadding(dp(16), dp(8), dp(16), dp(8));
        TextView foot = new TextView(this);
        foot.setText("The app is also confirming this automatically (including a root / privileged path if the normal API returns false). If a car Bluetooth prompt appears with the same number, tap Confirm there too.");
        foot.setTextColor(MUTED);
        foot.setTextSize(15);
        foot.setPadding(dp(16), dp(4), dp(16), dp(8));
        LinearLayout box = column();
        box.addView(tv);
        box.addView(big);
        box.addView(foot);
        ScrollView sc = new ScrollView(this);
        sc.addView(box);
        passkeyDialog = new AlertDialog.Builder(this)
                .setTitle("Confirm passkey")
                .setView(sc)
                .setPositiveButton("OK", null)
                .setCancelable(true)
                .create();
        try { passkeyDialog.show(); } catch (Throwable t) {
            log.add("passkey dialog failed: " + AdapterInfo.err(t));
        }
    }

    private void dismissPasskey() {
        try { if (passkeyDialog != null && passkeyDialog.isShowing()) passkeyDialog.dismiss(); }
        catch (Throwable ignored) { }
        passkeyDialog = null;
    }

    private EditText field(String value, String hint, int inputType) {
        EditText e = new EditText(this);
        e.setText(value);
        e.setHint(hint);
        e.setHintTextColor(MUTED);
        e.setTextColor(Color.WHITE);
        e.setTextSize(16);
        e.setSingleLine(true);
        e.setInputType(inputType);
        e.setBackgroundColor(0xFF2A3340);
        e.setPadding(dp(10), dp(8), dp(10), dp(8));
        return e;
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
