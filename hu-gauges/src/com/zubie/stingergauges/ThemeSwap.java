package com.zubie.stingergauges;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Auto drive-mode theme swap: when the drive mode the head unit reports changes, switch the dashboard
 * to the mapped layout (Sport → OEM+ Sport, Comfort/Eco/Smart → OEM+ Comfort by default). If the car
 * never reports a drive mode, the Sport/Comfort button on the dashboard is the manual fallback.
 */
public final class ThemeSwap {
    private ThemeSwap() { }
    public static final int MAX_RAW = 7;
    public static final String NO_CHANGE = "";
    /** What each pushed value means. 0-4 are BCMConstants.DriveMode; 5-7 are unmapped (possible Sport+/Custom/Smart). */
    public static final String[] RAW_LABEL = { "0  DEFAULT (Smart?)", "1  NORMAL = Comfort", "2  SPORT", "3  ECO", "4  SNOW",
            "5  Sport+ ? (unconfirmed)", "6  Custom ? (unconfirmed)", "7  Smart ? (unconfirmed)" };
    static final String[] DEF = { Layouts.COMFORT, Layouts.COMFORT, Layouts.SPORT, Layouts.COMFORT, Layouts.COMFORT,
            Layouts.SPORT, NO_CHANGE, Layouts.COMFORT };

    public static boolean enabled() { return Hub.prefs.getBoolean("dmSwap", true); }
    public static void setEnabled(boolean b) { Hub.prefs.edit().putBoolean("dmSwap", b).commit(); if (b) applied = -2; }
    public static String target(int raw) { return raw < 0 || raw > MAX_RAW ? NO_CHANGE : Hub.prefs.getString("dmMap_" + raw, DEF[raw]); }
    public static void setTarget(int raw, String layout) { Hub.prefs.edit().putString("dmMap_" + raw, layout).commit(); applied = -2; }
    public static void resetMap() { for (int i = 0; i <= MAX_RAW; i++) Hub.prefs.edit().remove("dmMap_" + i).commit(); applied = -2; }

    private static int seen = -1, applied = -2;
    private static long seenAt, firstSampleAt;
    public static volatile String last = "";

    /** True once the head unit has reported a drive mode this session. */
    public static volatile boolean available;

    /** Called every sample from the Hub thread. */
    static void check(double mode, boolean ok, long now) {
        if (firstSampleAt == 0) firstSampleAt = now;
        if (!ok || Double.isNaN(mode)) return;
        available = true;
        int m = (int) Math.round(mode);
        if (m != seen) { seen = m; seenAt = now; return; }
        if (now - seenAt < 500 || m == applied) return;   // debounce 0.5 s
        applied = m;
        if (!enabled()) return;
        String to = target(m);
        if (to.length() == 0) { last = Sig.modeName(m) + ": no change (mapped to keep the current layout)"; return; }
        int idx = Layouts.indexOf(to);
        if (idx < 0) { last = Sig.modeName(m) + ": layout \"" + to + "\" not found"; return; }
        if (idx != Layouts.active) { Layouts.active = idx; Layouts.save(); }
        last = Sig.modeName(m) + " → " + to + " at " + new SimpleDateFormat("h:mm:ss a", Locale.US).format(new Date(now));
    }

    /** Manual fallback: flip between the two OEM+ themes. Returns the new layout name. */
    public static String manualToggle() {
        String to = Layouts.cur().name.equals(Layouts.SPORT) ? Layouts.COMFORT : Layouts.SPORT;
        int idx = Layouts.indexOf(to);
        if (idx < 0) { Layouts.all.add(Layouts.preset(to)); idx = Layouts.all.size() - 1; }
        Layouts.active = idx; Layouts.save();
        last = "Manual: " + to;
        return to;
    }

    public static String status() {
        if (!available) {
            long waited = firstSampleAt == 0 ? 0 : (System.currentTimeMillis() - firstSampleAt) / 1000;
            return "Drive mode not reported" + (waited > 0 ? " (" + waited + " s)" : "") + ". Use the Sport/Comfort button on the dashboard.";
        }
        return "Drive mode " + Sig.format(Sig.DMODE, Hub.now[Sig.DMODE]) + (enabled() ? " · auto swap on" : " · auto swap off") + (last.length() > 0 ? "\nLast: " + last : "");
    }
}
