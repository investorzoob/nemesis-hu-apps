package com.zubie.stingergauges;

import android.graphics.RectF;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Saved dashboard layouts. Gauge rectangles are fractions of the dashboard area. */
public final class Layouts {
    private Layouts() { }
    public static final int DIAL = 0, BAR = 1, DIGITAL = 2, SPARK = 3, OEM_SPORT = 4, OEM_COMFORT = 5, JB4_DIAL = 6, JB4_GRAPH = 7, G70_CLUSTER = 8, G70_MID = 9;
    public static final String[] STYLE = { "Dial (plain)", "Bar", "Digital", "Sparkline", "OEM+ dial – Sport (red)", "OEM+ dial – Comfort (white/blue)",
            "JB4 dial (colored arc, blue hub)", "JB4 graph tile", "Cluster dial (chrome bezel)", "MID panel (gear, temp, bars, odo)" };
    public static final String SPORT = "OEM+ Sport", COMFORT = "OEM+ Comfort", JB4 = "JB4 Classic", STINGER_OEM = "Stinger OEM";
    /** v0.7: same preset set and look as OBD Gauges v1.0.5 (JB4 style), filled with signals the head unit really has. */
    public static final String[] PRESETS = { "Street", STINGER_OEM, JB4, "Drag", "Cruise", SPORT, COMFORT };

    /** Colours from OBD Gauges (GAUGE_COLORS / zones). */
    public static final int GREEN = 0xFF2EE53A, RED = 0xFFFF1E1E, BLUE = 0xFF1E88FF, CYAN = 0xFF00E5FF, ORANGE = 0xFFFF9100;
    public static final int[] COLORS = { 0, GREEN, RED, BLUE, CYAN, ORANGE, 0xFFFFEA00, 0xFFD500F9, 0xFFFFFFFF };
    public static final String[] COLOR_NAMES = { "Default", "Green", "Red", "Blue", "Cyan", "Orange", "Yellow", "Purple", "White" };

    public static final class Gauge {
        public int ch, style;
        public final RectF r = new RectF();
        /** JB4 styles: arc/fill colour (0 = default), scale (NaN = channel default), colour zones. */
        public int color;
        public float min = Float.NaN, max = Float.NaN;
        public boolean zOn, zLow, zAbs;
        public float zO, zR;
        public Gauge(int ch, int style, float l, float t, float rr, float b) { this.ch = ch; this.style = style; r.set(l, t, rr, b); }
        Gauge col(int c) { color = c; return this; }
        Gauge mm(float a, float b) { min = a; max = b; return this; }
        Gauge z(float o, float rd) { zOn = true; zO = o; zR = rd; return this; }
        Gauge zLow(float o, float rd) { z(o, rd); zLow = true; return this; }
        Gauge zAbs(float o, float rd) { z(o, rd); zAbs = true; return this; }
        public double lo() { return Float.isNaN(min) ? Sig.MIN[ch] : min; }
        public double hi() { return Float.isNaN(max) ? Sig.MAX[ch] : max; }
        /** Zone colour for a value, or 0 when zones are off / no reading. */
        public int zoneColor(double v) {
            if (!zOn || Double.isNaN(v)) return 0;
            double x = zAbs ? Math.abs(v) : v;
            if (!zLow) return x >= zR ? RED : x >= zO ? ORANGE : GREEN;
            return x <= zR ? RED : x <= zO ? ORANGE : GREEN;
        }
        Gauge copy() {
            Gauge g = new Gauge(ch, style, r.left, r.top, r.right, r.bottom);
            g.color = color; g.min = min; g.max = max; g.zOn = zOn; g.zLow = zLow; g.zAbs = zAbs; g.zO = zO; g.zR = zR;
            return g;
        }
    }
    public static final class Layout {
        public String name;
        public final List<Gauge> gauges = new ArrayList<Gauge>();
        Layout(String n) { name = n; }
    }

    public static final List<Layout> all = new ArrayList<Layout>();
    public static int active;

    public static Layout cur() {
        if (all.isEmpty()) defaults();
        if (active >= all.size()) active = 0;
        return all.get(active);
    }

    static void defaults() {
        all.clear();
        for (String n : PRESETS) all.add(preset(n));
        active = 0;
    }

    public static int indexOf(String name) {
        for (int i = 0; i < all.size(); i++) if (all.get(i).name.equals(name)) return i;
        return -1;
    }

    public static boolean isOem(Layout l) {
        for (Gauge g : l.gauges) if (g.style == OEM_SPORT || g.style == OEM_COMFORT || g.style == G70_CLUSTER || g.style == G70_MID) return true;
        return false;
    }

    private static Gauge jd(int ch, float x0, float y0, float x1, float y1) { return new Gauge(ch, JB4_DIAL, x0 / 24f, y0 / 24f, x1 / 24f, y1 / 24f); }
    private static Gauge jg(int ch, float x0, float y0, float x1, float y1) { return new Gauge(ch, JB4_GRAPH, x0 / 24f, y0 / 24f, x1 / 24f, y1 / 24f); }

    /** Factory layouts (24 x 24 grid like OBD Gauges' landscape presets). */
    public static Layout preset(String name) {
        Layout l = new Layout(name);
        List<Gauge> g = l.gauges;
        if (name.equals(STINGER_OEM) || name.equals("G70 OEM")) {
            // Chrome-bezel cluster layout: speedo left, MID panel centre, right dial = throttle % (no RPM on the head unit)
            final float a = 0.345f;
            g.add(new Gauge(Sig.SPEED, G70_CLUSTER, 0f, 0f, a, 1f).mm(0, 180));
            g.add(new Gauge(Sig.GEAR, G70_MID, a, 0.04f, 1f - a, 0.96f));
            g.add(new Gauge(Sig.PEDAL, G70_CLUSTER, 1f - a, 0f, 1f, 1f).col(BLUE).mm(0, 100));
        } else if (name.equals(SPORT) || name.equals(COMFORT)) {
            boolean sport = name.equals(SPORT);
            int st = sport ? OEM_SPORT : OEM_COMFORT;
            final float a = 1f / 3f, w = 1f / 9f;
            // Cluster look: big speedometer left, big right dial, six matching info dials between (no drive-mode dial: no data yet)
            g.add(new Gauge(Sig.SPEED, st, 0f, 0f, a, 1f));
            g.add(new Gauge(sport ? Sig.WHP : Sig.PEDAL, st, 1f - a, 0f, 1f, 1f));
            int[] top = sport ? new int[] { Sig.PEDAL, Sig.GEAR, Sig.STEER } : new int[] { Sig.GPS, Sig.GEAR, Sig.STEER };
            int[] bot = sport ? new int[] { Sig.GLONG, Sig.GLAT, Sig.BRAKE } : new int[] { Sig.GLONG, Sig.BAT12, Sig.TRIP };
            for (int i = 0; i < 3; i++) {
                g.add(new Gauge(top[i], st, a + w * i, 0f, a + w * (i + 1), 0.5f));
                g.add(new Gauge(bot[i], st, a + w * i, 0.5f, a + w * (i + 1), 1f));
            }
        } else if (name.equals(JB4)) {
            // OBD Gauges "JB4 Classic": 3 x 2, graph / graph / dial over dial / dial / graph
            g.add(jg(Sig.SPEED, 0, 0, 8, 12).mm(0, 160));
            g.add(jg(Sig.PEDAL, 8, 0, 16, 12).mm(0, 100).z(80, 95));
            g.add(jd(Sig.GLONG, 16, 0, 24, 12).mm(-0.5f, 1.2f).z(0.6f, 0.9f));
            g.add(jd(Sig.WHP, 0, 12, 8, 24).col(RED).mm(0, 450));
            g.add(jd(Sig.GEAR, 8, 12, 16, 24).col(RED).mm(0, 3));
            g.add(jg(Sig.BRAKE, 16, 12, 24, 24).mm(0, 100).z(60, 85));
        } else if (name.equals("Drag")) {
            // OBD Gauges "Drag": graphs up top, power + g below
            g.add(jg(Sig.PEDAL, 0, 0, 6, 12).mm(0, 100).z(80, 95));
            g.add(jg(Sig.SPEED, 6, 0, 12, 12).mm(0, 160));
            g.add(jd(Sig.SPEED, 12, 0, 18, 12).col(CYAN).mm(0, 160));
            g.add(jd(Sig.GEAR, 18, 0, 24, 12).col(RED).mm(0, 3));
            g.add(jg(Sig.GLONG, 0, 12, 6, 24).col(BLUE).mm(-0.5f, 1.2f));
            g.add(jd(Sig.WHP, 6, 12, 12, 24).col(CYAN).mm(0, 450));
            g.add(jg(Sig.BRAKE, 12, 12, 18, 24).col(RED).mm(0, 100));
            g.add(jd(Sig.GPS, 18, 12, 24, 24).col(CYAN).mm(0, 160));
        } else if (name.equals("Cruise")) {
            g.add(jd(Sig.SPEED, 0, 0, 6, 12).col(CYAN).mm(0, 160));
            g.add(jd(Sig.GEAR, 6, 0, 12, 12).col(RED).mm(0, 3));
            g.add(jd(Sig.BAT12, 12, 0, 18, 12).mm(0, 100).zLow(50, 30));
            g.add(jd(Sig.STEER, 18, 0, 24, 12).col(BLUE).mm(-540, 540));
            g.add(jd(Sig.TRIP, 0, 12, 6, 24).col(CYAN).mm(0, 100));
            g.add(jd(Sig.GPS, 6, 12, 12, 24).col(CYAN).mm(0, 160));
            g.add(jg(Sig.PEDAL, 12, 12, 18, 24).mm(0, 100).z(80, 95));
            g.add(jg(Sig.GLAT, 18, 12, 24, 24).mm(-1f, 1f).zAbs(0.6f, 0.9f));
        } else { // Street: OBD Gauges "Street" 4 x 2 dials and graphs
            g.add(jd(Sig.SPEED, 0, 0, 6, 12).col(CYAN).mm(0, 160));
            g.add(jg(Sig.PEDAL, 6, 0, 12, 12).mm(0, 100).z(80, 95));
            g.add(jd(Sig.GLONG, 12, 0, 18, 12).mm(-0.5f, 1.2f).z(0.6f, 0.9f));
            g.add(jd(Sig.GEAR, 18, 0, 24, 12).col(RED).mm(0, 3));
            g.add(jd(Sig.STEER, 0, 12, 6, 24).col(BLUE).mm(-540, 540));
            g.add(jd(Sig.WHP, 6, 12, 12, 24).col(CYAN).mm(0, 450));
            g.add(jd(Sig.BAT12, 12, 12, 18, 24).mm(0, 100).zLow(50, 30));
            g.add(jg(Sig.BRAKE, 18, 12, 24, 24).col(RED).mm(0, 100));
        }
        return l;
    }

    /** Puts the current layout back to its factory version (only for preset names). */
    public static boolean resetCurrent() {
        Layout c = cur();
        for (String n : PRESETS) if (n.equals(c.name)) { all.set(active, preset(n)); save(); return true; }
        return false;
    }

    static void load() {
        try {
            JSONObject o = new JSONObject(Hub.prefs.getString("layouts", ""));
            JSONArray ls = o.getJSONArray("l");
            all.clear();
            for (int i = 0; i < ls.length(); i++) {
                JSONObject lo = ls.getJSONObject(i);
                Layout l = new Layout(lo.getString("n"));
                JSONArray gs = lo.getJSONArray("g");
                for (int j = 0; j < gs.length(); j++) {
                    JSONArray a = gs.getJSONArray(j);
                    Gauge g = new Gauge(a.getInt(0), a.getInt(1), (float) a.getDouble(2), (float) a.getDouble(3), (float) a.getDouble(4), (float) a.getDouble(5));
                    if (g.ch < 0 || g.ch >= Sig.COUNT || g.style < 0 || g.style >= STYLE.length) continue;
                    if (a.length() >= 14) {
                        g.color = a.getInt(6); g.min = (float) a.optDouble(7, Double.NaN); g.max = (float) a.optDouble(8, Double.NaN);
                        g.zOn = a.getBoolean(9); g.zLow = a.getBoolean(10); g.zAbs = a.getBoolean(11); g.zO = (float) a.getDouble(12); g.zR = (float) a.getDouble(13);
                    }
                    l.gauges.add(g);
                }
                all.add(l);
            }
            active = o.optInt("a", 0);
        } catch (Exception e) { defaults(); }
        if (all.isEmpty()) defaults();
        for (Layout l : all) {
            if ("G70 OEM".equals(l.name)) l.name = STINGER_OEM;
        }
        // v0.7: the built-in presets become the OBD Gauges (JB4-style) set; custom layouts are kept, drive-mode gauges (no data) removed
        if (!Hub.prefs.getBoolean("presets7", false)) {
            List<Layout> custom = new ArrayList<Layout>();
            for (Layout l : all) {
                boolean builtIn = false;
                for (String n : PRESETS) if (n.equals(l.name)) builtIn = true;
                if (!builtIn) {
                    for (int k = l.gauges.size() - 1; k >= 0; k--) if (l.gauges.get(k).ch == Sig.DMODE) l.gauges.remove(k);
                    custom.add(l);
                }
            }
            all.clear();
            for (String n : PRESETS) all.add(preset(n));
            all.addAll(custom);
            active = 0;
            Hub.prefs.edit().putBoolean("presets7", true).putBoolean("presets2", true).putBoolean("presets8", true).commit();
            save();
        }
        // v0.8: add the cluster OEM preset (right after Street) without touching anything else
        if (!Hub.prefs.getBoolean("presets8", false)) {
            if (indexOf(STINGER_OEM) < 0 && indexOf("G70 OEM") < 0) {
                Layout cur = cur();
                all.add(Math.min(1, all.size()), preset(STINGER_OEM));
                active = all.indexOf(cur);
            }
            Hub.prefs.edit().putBoolean("presets8", true).commit();
            save();
        }
    }

    public static void save() {
        try {
            JSONArray ls = new JSONArray();
            for (Layout l : all) {
                JSONArray gs = new JSONArray();
                for (Gauge g : l.gauges) {
                    JSONArray a = new JSONArray();
                    a.put(g.ch).put(g.style).put(g.r.left).put(g.r.top).put(g.r.right).put(g.r.bottom);
                    a.put(g.color).put(Float.isNaN(g.min) ? JSONObject.NULL : (Object) (double) g.min).put(Float.isNaN(g.max) ? JSONObject.NULL : (Object) (double) g.max)
                     .put(g.zOn).put(g.zLow).put(g.zAbs).put((double) g.zO).put((double) g.zR);
                    gs.put(a);
                }
                ls.put(new JSONObject().put("n", l.name).put("g", gs));
            }
            Hub.prefs.edit().putString("layouts", new JSONObject().put("l", ls).put("a", active).toString()).commit();
        } catch (Exception ignored) { }
    }

    public static Layout add(String name) {
        Layout l = new Layout(name);
        for (Gauge g : cur().gauges) l.gauges.add(g.copy());
        all.add(l);
        active = all.size() - 1;
        save();
        return l;
    }
}
