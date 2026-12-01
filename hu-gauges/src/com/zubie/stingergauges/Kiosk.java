package com.zubie.stingergauges;

import java.util.ArrayList;
import java.util.List;

/** v0.4 settings: tab bar mode, auto-hide timeout, lock icon, which tabs show and in what order. */
final class Kiosk {
    private Kiosk() { }
    static final int AUTO = 0, HIDDEN = 1, SHOWN = 2;
    static final String[] MODES = { "Auto-hide", "Always hidden", "Always shown" };
    static final float DEF_TIMEOUT = 10f, MIN_TIMEOUT = 3f, MAX_TIMEOUT = 120f;

    static int mode() { return Hub.prefs.getInt("tabsMode", AUTO); }
    static void setMode(int m) { Hub.prefs.edit().putInt("tabsMode", m).commit(); }
    static float timeout() { return Hub.prefs.getFloat("tabsTimeout", DEF_TIMEOUT); }
    static void setTimeout(float s) { Hub.prefs.edit().putFloat("tabsTimeout", Math.max(MIN_TIMEOUT, Math.min(MAX_TIMEOUT, Math.round(s)))).commit(); }
    static void resetTimeout() { Hub.prefs.edit().remove("tabsTimeout").commit(); }
    static boolean lockIcon() { return Hub.prefs.getBoolean("lockIcon", true); }
    static void setLockIcon(boolean b) { Hub.prefs.edit().putBoolean("lockIcon", b).commit(); }

    /** Tab indices in display order (always contains every tab once). */
    static List<Integer> order() {
        List<Integer> out = new ArrayList<Integer>();
        for (String s : Hub.prefs.getString("tabOrder", "").split(",")) {
            try { int i = Integer.parseInt(s.trim()); if (i >= 0 && i < MainActivity.TABS.length && !out.contains(i)) out.add(i); } catch (NumberFormatException ignored) { }
        }
        for (int i = 0; i < MainActivity.TABS.length; i++) if (!out.contains(i)) out.add(i);
        return out;
    }
    static void setOrder(List<Integer> o) {
        StringBuilder b = new StringBuilder();
        for (int i : o) { if (b.length() > 0) b.append(','); b.append(i); }
        Hub.prefs.edit().putString("tabOrder", b.toString()).commit();
    }
    static void move(int tab, int dir) {
        List<Integer> o = order();
        int p = o.indexOf(tab), q = p + dir;
        if (p < 0 || q < 0 || q >= o.size()) return;
        o.set(p, o.get(q)); o.set(q, tab);
        setOrder(o);
    }
    /** Settings can never be hidden, so it is always reachable. */
    static boolean shown(int tab) { return tab == MainActivity.T_SET || !Hub.prefs.getBoolean("tabHide_" + tab, false); }
    static void setShown(int tab, boolean s) { if (tab != MainActivity.T_SET) Hub.prefs.edit().putBoolean("tabHide_" + tab, !s).commit(); }
    static void resetTabs() {
        android.content.SharedPreferences.Editor e = Hub.prefs.edit().remove("tabOrder");
        for (int i = 0; i < MainActivity.TABS.length; i++) e.remove("tabHide_" + i);
        e.commit();
    }
}
