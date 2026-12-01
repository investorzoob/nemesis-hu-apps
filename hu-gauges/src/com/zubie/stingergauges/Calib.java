package com.zubie.stingergauges;

import android.content.SharedPreferences;

/** Turns raw pedal / brake readings into percent. Defaults follow what community apps saw. */
public final class Calib {
    public float pedalMin = 0f, pedalMax = 100f, brakeMin = 0f, brakeMax = 100f;
    public boolean pedalAuto = true, brakeAuto = true;
    public float steerRatio = 12.9f, wheelbaseM = 2.906f; // Stinger wheelbase 114.4 in; steer ratio still an estimate
    /** Highest raw values seen this session (helps calibrate). */
    public volatile double pedalSeenMax = Double.NaN, brakeSeenMax = Double.NaN, pedalSeenMin = Double.NaN;

    public double pedalPct(double raw) {
        if (Double.isNaN(pedalSeenMax) || raw > pedalSeenMax) pedalSeenMax = raw;
        if (Double.isNaN(pedalSeenMin) || raw < pedalSeenMin) pedalSeenMin = raw;
        if (pedalAuto) {
            // getAccelPdlVal is usually already percent; some units report 0..254
            if (pedalSeenMax > 101) return clamp(raw / 254.0 * 100.0);
            return clamp(raw);
        }
        return clamp((raw - pedalMin) / Math.max(0.001, pedalMax - pedalMin) * 100.0);
    }

    public double brakePct(double raw) {
        if (Double.isNaN(brakeSeenMax) || raw > brakeSeenMax) brakeSeenMax = raw;
        if (brakeAuto) {
            double top = Math.max(brakeSeenMax, 1.0);
            return clamp(raw / top * 100.0);
        }
        return clamp((raw - brakeMin) / Math.max(0.001, brakeMax - brakeMin) * 100.0);
    }

    static double clamp(double v) { return v < 0 ? 0 : v > 100 ? 100 : v; }

    public void load(SharedPreferences p) {
        pedalMin = p.getFloat("pmin", 0); pedalMax = p.getFloat("pmax", 100); pedalAuto = p.getBoolean("pauto", true);
        brakeMin = p.getFloat("bmin", 0); brakeMax = p.getFloat("bmax", 100); brakeAuto = p.getBoolean("bauto", true);
        steerRatio = p.getFloat("sratio", 12.9f); wheelbaseM = p.getFloat("wb", 2.906f);
    }

    public void save(SharedPreferences p) {
        p.edit().putFloat("pmin", pedalMin).putFloat("pmax", pedalMax).putBoolean("pauto", pedalAuto)
                .putFloat("bmin", brakeMin).putFloat("bmax", brakeMax).putBoolean("bauto", brakeAuto)
                .putFloat("sratio", steerRatio).putFloat("wb", wheelbaseM).commit();
    }
}
