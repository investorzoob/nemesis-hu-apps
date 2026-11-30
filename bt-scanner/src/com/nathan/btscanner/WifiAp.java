package com.nathan.btscanner;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.net.wifi.WifiConfiguration;
import android.net.wifi.WifiManager;
import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/** Wi-Fi chip/driver AP-mode report and a start/stop hotspot toggle (API 19 + root fallbacks). */
final class WifiAp {
    static final String DEFAULT_SSID = "G70-Hotspot";
    static final String DEFAULT_PASS = "genesisg70";
    static final String WIFI_AP_STATE_CHANGED = "android.net.wifi.WIFI_AP_STATE_CHANGED";
    static final int AP_DISABLING = 10, AP_DISABLED = 11, AP_ENABLING = 12, AP_ENABLED = 13, AP_FAILED = 14;

    interface Listener {
        void onLine(String line);
        void onStatus(String status);
        void onDone(boolean ok, String summary);
    }

    private final Context ctx;
    private final Handler h = new Handler(Looper.getMainLooper());
    private Listener listener;
    private BroadcastReceiver rx;

    WifiAp(Context ctx) { this.ctx = ctx.getApplicationContext(); }

    void setListener(Listener l) { this.listener = l; }

    void start() {
        if (rx != null) return;
        rx = new BroadcastReceiver() {
            public void onReceive(Context c, Intent i) {
                if (i == null || !WIFI_AP_STATE_CHANGED.equals(i.getAction())) return;
                int st = i.getIntExtra("wifi_state", -1);
                int prev = i.getIntExtra("previous_wifi_state", -1);
                line("WIFI_AP_STATE_CHANGED  " + apStateName(prev) + " → " + apStateName(st)
                        + "  extras=" + String.valueOf(i.getExtras()));
                status(apStateName(st) + "  " + shortChip());
            }
        };
        try {
            ctx.registerReceiver(rx, new IntentFilter(WIFI_AP_STATE_CHANGED));
        } catch (Throwable t) {
            line("WIFI_AP_STATE_CHANGED register failed: " + AdapterInfo.err(t));
        }
    }

    void stop() {
        try { if (rx != null) ctx.unregisterReceiver(rx); } catch (Throwable ignored) { }
        rx = null;
    }

    String shortStatus() {
        return apStateName(apState()) + "  " + shortChip();
    }

    String shortChip() {
        String iface = iface();
        String drv = driverName(iface);
        String ap = apModeHint(iface, drv);
        return "iface=" + iface + "  driver=" + drv + "  AP=" + ap;
    }

    /** Full report: chip, driver, AP support, current AP state, hidden API presence. */
    String report() {
        StringBuilder sb = new StringBuilder();
        PackageManager pm = ctx.getPackageManager();
        boolean feat;
        try { feat = pm.hasSystemFeature(PackageManager.FEATURE_WIFI); }
        catch (Throwable t) { feat = false; }
        sb.append("FEATURE_WIFI=").append(feat ? "yes" : "no").append('\n');
        WifiManager wm = wm();
        sb.append("WifiManager=").append(wm == null ? "null" : "present").append('\n');
        if (wm != null) {
            try { sb.append("Wi-Fi station: ").append(wifiStateName(wm.getWifiState())).append('\n'); }
            catch (Throwable t) { sb.append("getWifiState failed: ").append(AdapterInfo.err(t)).append('\n'); }
        }
        sb.append("isWifiApEnabled (reflection): ").append(String.valueOf(isApEnabled())).append('\n');
        sb.append("AP state: ").append(apStateName(apState())).append('\n');
        sb.append("setWifiApEnabled present: ").append(hasSetAp()).append('\n');
        sb.append("getWifiApConfiguration present: ").append(hasMethod("getWifiApConfiguration")).append('\n');
        String iface = iface();
        sb.append("wifi interface: ").append(iface).append('\n');
        sb.append("props: wifi.interface=").append(prop("wifi.interface"))
                .append("  wifi.driver.name=").append(prop("wifi.driver.name"))
                .append("  wlan.driver.interface=").append(prop("wlan.driver.interface"))
                .append('\n');
        sb.append("driver: ").append(driverName(iface)).append('\n');
        sb.append("AP mode hint: ").append(apModeHint(iface, driverName(iface))).append('\n');
        sb.append("sysfs uevent:\n").append(indent(Shell.readFile("/sys/class/net/" + iface + "/device/uevent", 4000))).append('\n');
        sb.append("/proc/net/wireless:\n").append(indent(Shell.readFile("/proc/net/wireless", 2000))).append('\n');
        sb.append("/sys/class/net: ").append(listNet()).append('\n');
        sb.append("iw: ").append(Privilege.oneLine(Shell.run("command -v iw; iw list 2>/dev/null | sed -n '1,80p'", 4000))).append('\n');
        sb.append("iwconfig: ").append(Privilege.oneLine(Shell.run("command -v iwconfig; iwconfig 2>/dev/null", 3000))).append('\n');
        sb.append("ndc softap status: ").append(Privilege.oneLine(Shell.run("ndc softap status 2>&1", 3000))).append('\n');
        return sb.toString();
    }

    void setEnabled(final String ssid, final String pass, final boolean enable) {
        new Thread(new Runnable() {
            public void run() { setEnabledSync(ssid, pass, enable); }
        }, "wifi-ap").start();
    }

    private void setEnabledSync(String ssid, String pass, boolean enable) {
        if (enable) {
            if (ssid == null || ssid.trim().length() == 0) ssid = DEFAULT_SSID;
            else ssid = ssid.trim();
            if (pass == null) pass = "";
            pass = pass.trim();
            if (pass.length() > 0 && pass.length() < 8) {
                done(false, "Hotspot password must be at least 8 characters for WPA2, or leave it empty for an open AP");
                return;
            }
        }
        line(enable ? "=== Start Wi-Fi hotspot  SSID=" + ssid + "  security="
                + (pass.length() == 0 ? "open" : "WPA2") + " ==="
                : "=== Stop Wi-Fi hotspot ===");
        line(shortChip());
        boolean ok = false;
        String how = "";
        if (enable) {
            ok = trySetApApi(ssid, pass, true);
            how = "setWifiApEnabled API";
            if (!ok) {
                line(how + " failed or returned false — trying root/ndc fallbacks");
                ok = tryRootStart(ssid, pass);
                how = "root/ndc";
            }
        } else {
            ok = trySetApApi(null, null, false);
            how = "setWifiApEnabled(false) API";
            if (!ok) {
                line(how + " failed or returned false — trying root/ndc stop");
                ok = tryRootStop();
                how = "root/ndc stop";
            }
        }
        // Re-read state after a short wait
        try { Thread.sleep(800); } catch (InterruptedException ignored) { }
        boolean now = Boolean.TRUE.equals(isApEnabled());
        String summary = (enable ? "Start" : "Stop") + " via " + how
                + "  returned=" + ok + "  isWifiApEnabled=" + now
                + "  state=" + apStateName(apState());
        line(summary);
        status(shortStatus());
        boolean success = enable ? (ok || now) : (ok || !now);
        done(success, summary);
    }

    private boolean trySetApApi(String ssid, String pass, boolean enable) {
        WifiManager wm = wm();
        if (wm == null) { line("WifiManager is null"); return false; }
        try {
            if (enable) {
                try {
                    if (wm.isWifiEnabled()) {
                        boolean off = wm.setWifiEnabled(false);
                        line("setWifiEnabled(false) before AP (station must usually be off) returned " + off);
                    }
                } catch (Throwable t) {
                    line("setWifiEnabled(false) failed: " + AdapterInfo.err(t));
                }
            }
            WifiConfiguration cfg = enable ? buildConfig(ssid, pass) : null;
            Method m = findSetAp(wm);
            if (m == null) {
                line("setWifiApEnabled(WifiConfiguration,boolean) not present on this WifiManager");
                return false;
            }
            Object r = m.invoke(wm, cfg, Boolean.valueOf(enable));
            line("setWifiApEnabled(" + enable + ") returned " + r
                    + (cfg != null ? "  SSID=" + cfg.SSID : ""));
            return Boolean.TRUE.equals(r);
        } catch (Throwable t) {
            Throwable c = t.getCause() != null ? t.getCause() : t;
            line("setWifiApEnabled(" + enable + ") failed: " + AdapterInfo.err(c));
            return false;
        }
    }

    private WifiConfiguration buildConfig(String ssid, String pass) {
        WifiConfiguration cfg = new WifiConfiguration();
        cfg.SSID = ssid;
        cfg.allowedAuthAlgorithms.clear();
        cfg.allowedProtocols.clear();
        cfg.allowedKeyManagement.clear();
        cfg.allowedPairwiseCiphers.clear();
        cfg.allowedGroupCiphers.clear();
        if (pass == null || pass.length() == 0) {
            cfg.allowedKeyManagement.set(WifiConfiguration.KeyMgmt.NONE);
            line("AP config: open (no password)");
        } else {
            cfg.preSharedKey = pass;
            int wpa2 = keyMgmt("WPA2_PSK", 4);
            if (wpa2 >= 0) cfg.allowedKeyManagement.set(wpa2);
            else cfg.allowedKeyManagement.set(WifiConfiguration.KeyMgmt.WPA_PSK);
            cfg.allowedAuthAlgorithms.set(WifiConfiguration.AuthAlgorithm.OPEN);
            line("AP config: WPA2-PSK (KeyMgmt=" + wpa2 + ")");
        }
        try {
            Method setCfg = wm().getClass().getMethod("setWifiApConfiguration", WifiConfiguration.class);
            Object r = setCfg.invoke(wm(), cfg);
            line("setWifiApConfiguration returned " + r);
        } catch (Throwable t) {
            line("setWifiApConfiguration skipped: " + AdapterInfo.err(t));
        }
        return cfg;
    }

    private boolean tryRootStart(String ssid, String pass) {
        String iface = iface();
        boolean ok = false;
        // Android 4.4 netd softap
        String sec = pass.length() == 0 ? "open" : "wpa2-psk";
        String key = pass.length() == 0 ? "none" : pass;
        String[] cmds = {
            "ndc softap fwreload " + iface + " AP",
            "ndc softap set " + iface + " " + shellQuote(ssid) + " broadcast 6 " + sec + " " + shellQuote(key),
            "ndc softap startap",
        };
        for (int i = 0; i < cmds.length; i++) {
            String r = Shell.isUid0() ? Shell.run(cmds[i], 4000) : Shell.su(cmds[i], 4000);
            line("$ " + cmds[i] + "\n  " + Privilege.oneLine(r));
            if (r != null && r.toLowerCase().contains("200") && !r.toLowerCase().contains("error")) ok = true;
        }
        // hostapd if present (best-effort; do not claim success from mere launch)
        String hostapd = Shell.run("command -v hostapd; ls /system/bin/hostapd /system/bin/hostapd_ath6kl 2>/dev/null", 2000);
        line("hostapd: " + Privilege.oneLine(hostapd));
        return Boolean.TRUE.equals(isApEnabled()) || ok;
    }

    private boolean tryRootStop() {
        String[] cmds = { "ndc softap stopap", "ndc softap fwreload " + iface() + " STA" };
        boolean ok = false;
        for (int i = 0; i < cmds.length; i++) {
            String r = Shell.isUid0() ? Shell.run(cmds[i], 4000) : Shell.su(cmds[i], 4000);
            line("$ " + cmds[i] + "\n  " + Privilege.oneLine(r));
            if (r != null && r.toLowerCase().contains("200")) ok = true;
        }
        return !Boolean.TRUE.equals(isApEnabled()) || ok;
    }

    Boolean isApEnabled() {
        WifiManager wm = wm();
        if (wm == null) return null;
        try {
            Method m = wm.getClass().getMethod("isWifiApEnabled");
            Object r = m.invoke(wm);
            if (r instanceof Boolean) return (Boolean) r;
            return null;
        } catch (Throwable t) {
            return null;
        }
    }

    int apState() {
        WifiManager wm = wm();
        if (wm == null) return -1;
        try {
            Method m = wm.getClass().getMethod("getWifiApState");
            Object r = m.invoke(wm);
            if (r instanceof Integer) return ((Integer) r).intValue();
        } catch (Throwable ignored) { }
        Boolean on = isApEnabled();
        if (Boolean.TRUE.equals(on)) return AP_ENABLED;
        if (Boolean.FALSE.equals(on)) return AP_DISABLED;
        return -1;
    }

    static String apStateName(int s) {
        if (s == AP_DISABLING) return "DISABLING";
        if (s == AP_DISABLED) return "DISABLED";
        if (s == AP_ENABLING) return "ENABLING";
        if (s == AP_ENABLED) return "ENABLED";
        if (s == AP_FAILED) return "FAILED";
        if (s < 0) return "unknown";
        return "state " + s;
    }

    private static String wifiStateName(int s) {
        if (s == WifiManager.WIFI_STATE_DISABLING) return "DISABLING";
        if (s == WifiManager.WIFI_STATE_DISABLED) return "DISABLED";
        if (s == WifiManager.WIFI_STATE_ENABLING) return "ENABLING";
        if (s == WifiManager.WIFI_STATE_ENABLED) return "ENABLED";
        if (s == WifiManager.WIFI_STATE_UNKNOWN) return "UNKNOWN";
        return "state " + s;
    }

    private String iface() {
        String p = prop("wifi.interface");
        if (p.length() > 0 && !"unset".equals(p)) return p;
        p = prop("wlan.driver.interface");
        if (p.length() > 0 && !"unset".equals(p)) return p;
        if (new File("/sys/class/net/wlan0").exists()) return "wlan0";
        if (new File("/sys/class/net/wlan1").exists()) return "wlan1";
        if (new File("/sys/class/net/eth0").exists()) return "eth0";
        return "wlan0";
    }

    private String driverName(String iface) {
        String drv = prop("wifi.driver.name");
        String link = Shell.readFile("/sys/class/net/" + iface + "/device/driver", 200);
        // driver is usually a symlink; readlink is better
        String rl = Shell.run("readlink -f /sys/class/net/" + iface + "/device/driver 2>/dev/null"
                + " || readlink /sys/class/net/" + iface + "/device/driver 2>/dev/null"
                + " || ls -l /sys/class/net/" + iface + "/device/driver 2>/dev/null", 2000);
        String uevent = Shell.readFile("/sys/class/net/" + iface + "/device/uevent", 2000);
        String fromUevent = "";
        if (uevent != null) {
            String[] lines = uevent.split("\n");
            for (int i = 0; i < lines.length; i++) {
                if (lines[i].startsWith("DRIVER=")) fromUevent = lines[i].substring(7).trim();
                if (lines[i].startsWith("OF_COMPATIBLE") && fromUevent.length() == 0)
                    fromUevent = lines[i];
            }
        }
        StringBuilder sb = new StringBuilder();
        if (drv.length() > 0 && !"unset".equals(drv)) sb.append(drv);
        if (fromUevent.length() > 0) {
            if (sb.length() > 0) sb.append(" / ");
            sb.append(fromUevent);
        }
        String rlOne = Privilege.oneLine(rl);
        if (rlOne.length() > 0 && !rlOne.contains("missing") && !rlOne.contains("not found")) {
            if (sb.length() > 0) sb.append(" / ");
            sb.append(rlOne);
        }
        return sb.length() == 0 ? "unknown" : sb.toString();
    }

    private String apModeHint(String iface, String driver) {
        String iw = Shell.run("iw phy 2>/dev/null | grep -A20 'Supported interface modes' ; iw list 2>/dev/null | grep -A20 'Supported interface modes'", 4000);
        if (iw != null && iw.contains("AP")) return "yes (iw lists AP)";
        // Common mobile/automotive chips that support AP
        String d = (driver == null ? "" : driver).toLowerCase();
        if (d.contains("bcmdhd") || d.contains("bcm") || d.contains("wl")
                || d.contains("wcnss") || d.contains("prima") || d.contains("qca")
                || d.contains("ath") || d.contains("nl80211") || d.contains("rtl")
                || d.contains("broadcom") || d.contains("icomm") || d.contains("ssv")
                || d.contains("tcc") || d.contains("telechips") || d.contains("wlan")) {
            if (iw != null && iw.contains("not found") && (d.contains("bcmdhd") || d.contains("bcm")
                    || d.contains("wcnss") || d.contains("qca") || d.contains("prima")))
                return "likely (chip usually supports AP; iw not available to confirm)";
        }
        if (hasSetAp()) return "unknown (setWifiApEnabled is present; driver not confirmed)";
        return "unknown";
    }

    private WifiManager wm() {
        try { return (WifiManager) ctx.getSystemService(Context.WIFI_SERVICE); }
        catch (Throwable t) { return null; }
    }

    private boolean hasSetAp() { return findSetAp(wm()) != null; }

    private boolean hasMethod(String name) {
        WifiManager wm = wm();
        if (wm == null) return false;
        Method[] ms = wm.getClass().getMethods();
        for (int i = 0; i < ms.length; i++) if (name.equals(ms[i].getName())) return true;
        return false;
    }

    private static Method findSetAp(WifiManager wm) {
        if (wm == null) return null;
        try {
            return wm.getClass().getMethod("setWifiApEnabled", WifiConfiguration.class, boolean.class);
        } catch (Throwable t) {
            try {
                return wm.getClass().getDeclaredMethod("setWifiApEnabled", WifiConfiguration.class, boolean.class);
            } catch (Throwable t2) {
                return null;
            }
        }
    }

    private static int keyMgmt(String field, int fallback) {
        try {
            Field f = WifiConfiguration.KeyMgmt.class.getField(field);
            return f.getInt(null);
        } catch (Throwable t) {
            return fallback;
        }
    }

    private static String prop(String key) {
        try {
            Class<?> c = Class.forName("android.os.SystemProperties");
            Method m = c.getMethod("get", String.class, String.class);
            Object r = m.invoke(null, key, "unset");
            return r == null ? "unset" : r.toString();
        } catch (Throwable t) {
            String r = Shell.run("getprop " + key, 1500);
            return Privilege.oneLine(r);
        }
    }

    private static String listNet() {
        File dir = new File("/sys/class/net");
        File[] fs = dir.listFiles();
        if (fs == null) return "(unreadable)";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < fs.length; i++) {
            if (i > 0) sb.append(", ");
            sb.append(fs[i].getName());
        }
        return sb.toString();
    }

    private static String indent(String s) {
        if (s == null || s.length() == 0) return "  (empty)";
        return "  " + s.replace("\n", "\n  ");
    }

    private static String shellQuote(String s) {
        if (s == null) return "''";
        return "'" + s.replace("'", "'\\''") + "'";
    }

    private void line(final String s) {
        if (listener == null) return;
        h.post(new Runnable() { public void run() { listener.onLine(s); } });
    }

    private void status(final String s) {
        if (listener == null) return;
        h.post(new Runnable() { public void run() { listener.onStatus(s); } });
    }

    private void done(final boolean ok, final String summary) {
        if (listener == null) return;
        h.post(new Runnable() { public void run() { listener.onDone(ok, summary); } });
    }
}
