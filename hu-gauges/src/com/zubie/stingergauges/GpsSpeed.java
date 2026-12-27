package com.zubie.stingergauges;

import android.content.Context;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Looper;
import android.os.SystemClock;

/**
 * Speed from the head unit's own navigation GPS (standard Android LocationManager). Used as a
 * cross-check for the performance timer, like the phone app's GPS column. Only speed is kept;
 * position never leaves this class and is never stored.
 */
final class GpsSpeed {
    private GpsSpeed() { }
    static volatile double mph = Double.NaN;
    static volatile long fixAtNs;
    static volatile int fixes;
    static volatile String status = "off";
    private static LocationListener l;
    private static LocationManager lm;

    static synchronized void start(Context c) {
        if (l != null) return;
        try {
            lm = (LocationManager) c.getApplicationContext().getSystemService(Context.LOCATION_SERVICE);
            if (lm == null || lm.getProvider(LocationManager.GPS_PROVIDER) == null) { status = "no GPS provider"; return; }
            l = new LocationListener() {
                public void onLocationChanged(Location loc) {
                    if (loc.hasSpeed()) { mph = loc.getSpeed() * 2.236936; fixAtNs = SystemClock.elapsedRealtimeNanos(); fixes++; status = "fix"; }
                }
                public void onStatusChanged(String p, int s, Bundle b) { }
                public void onProviderEnabled(String p) { status = "waiting for fix"; }
                public void onProviderDisabled(String p) { status = "GPS off"; }
            };
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 0, 0, l, Looper.getMainLooper());
            status = "waiting for fix";
        } catch (Throwable t) { status = "unavailable: " + t.getClass().getSimpleName(); l = null; }
    }

    /** Stop GPS updates (car off). The GPS engine stays on for as long as an app holds a request. */
    static synchronized void stop() {
        if (l == null) return;
        try { if (lm != null) lm.removeUpdates(l); } catch (Throwable ignored) { }
        l = null;
        mph = Double.NaN;
        status = "paused (car off)";
    }

    /** Latest GPS speed if the fix is under 2.5 s old, else NaN. */
    static double fresh() {
        if (Double.isNaN(mph)) return Double.NaN;
        long age = SystemClock.elapsedRealtimeNanos() - fixAtNs;
        return age >= 0 && age < 2500000000L ? mph : Double.NaN;
    }
}
