package com.zubie.stingergauges;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;

/**
 * Decides when the app should stop polling the car so the head unit and the car's modules can go
 * to sleep after the engine is switched off. Before this class the poll loop and the GPS request
 * ran for as long as the process lived, ignition off included.
 *
 * Asleep when any of these holds:
 *  - no car signal (speed, gear or odometer) has been readable for {@link #SILENT_MS};
 *  - the screen is off and the car is not moving, for {@link #SCREEN_OFF_MS};
 *  - no screen of this app is showing and the car is not moving, for {@link #HIDDEN_MS};
 *  - the system said it is shutting down.
 * While asleep: GPS updates are removed and the car is read once every {@link #ASLEEP_POLL_MS}
 * only to notice it waking up. It wakes again when a car signal comes back while the screen is on,
 * the car moves, the screen comes on, or a screen of this app opens.
 */
final class CarPower {
    private CarPower() { }
    static final long SILENT_MS = 60000;
    static final long SCREEN_OFF_MS = 30000;
    static final long HIDDEN_MS = 120000;
    static final long ASLEEP_POLL_MS = 10000;

    static volatile boolean asleep;
    static volatile String why = "awake";
    static volatile long asleepSince;

    private static Context app;
    private static final Object lock = new Object();
    private static long lastCarSignal = System.currentTimeMillis();
    private static long screenOffStill = -1, hiddenStill = -1;
    private static volatile boolean screenOff, shuttingDown;
    private static volatile int visible;

    static synchronized void init(Context c) {
        if (app != null) return;
        app = c.getApplicationContext();
        try {
            IntentFilter f = new IntentFilter(Intent.ACTION_SCREEN_OFF);
            f.addAction(Intent.ACTION_SCREEN_ON);
            f.addAction(Intent.ACTION_SHUTDOWN);
            app.registerReceiver(new BroadcastReceiver() {
                @Override public void onReceive(Context ctx, Intent i) {
                    String a = i.getAction();
                    if (Intent.ACTION_SCREEN_OFF.equals(a)) screenOff = true;
                    else if (Intent.ACTION_SCREEN_ON.equals(a)) { screenOff = false; shuttingDown = false; poke(); }
                    else if (Intent.ACTION_SHUTDOWN.equals(a)) { shuttingDown = true; poke(); }
                }
            }, f);
        } catch (Throwable ignored) { }
    }

    /** Call from each Activity's onStart / onStop. */
    static void visible(boolean shown) {
        synchronized (lock) { visible = Math.max(0, visible + (shown ? 1 : -1)); }
        if (shown) poke();
    }

    /** Feed every poll result. speedMph is NaN when the car gave no speed. */
    static void feed(boolean carSignal, double speedMph) {
        long now = System.currentTimeMillis();
        boolean moving = !Double.isNaN(speedMph) && speedMph > 1;
        if (carSignal) lastCarSignal = now;
        screenOffStill = screenOff && !moving ? (screenOffStill < 0 ? now : screenOffStill) : -1;
        hiddenStill = visible == 0 && !moving ? (hiddenStill < 0 ? now : hiddenStill) : -1;
        String reason = null;
        if (shuttingDown) reason = "system shutting down";
        else if (now - lastCarSignal >= SILENT_MS) reason = "no car signals for " + (SILENT_MS / 1000) + " s (car off?)";
        else if (screenOffStill >= 0 && now - screenOffStill >= SCREEN_OFF_MS) reason = "screen off, car not moving";
        else if (hiddenStill >= 0 && now - hiddenStill >= HIDDEN_MS) reason = "app not on screen, car not moving";
        set(reason);
    }

    private static void set(String reason) {
        boolean sleep = reason != null;
        if (sleep == asleep) { if (sleep) why = reason; return; }
        asleep = sleep;
        why = sleep ? reason : "awake";
        if (sleep) { asleepSince = System.currentTimeMillis(); GpsSpeed.stop(); DatcOutsideTemp.pause(); }
        else if (app != null) { GpsSpeed.start(app); DatcOutsideTemp.resume(); }
    }

    /** Wake the poll loop early (screen on, a screen of the app opened). */
    static void poke() {
        synchronized (lock) {
            // a fresh chance: the next poll decides again from real signals
            lastCarSignal = Math.max(lastCarSignal, System.currentTimeMillis() - SILENT_MS + ASLEEP_POLL_MS + 5000);
            hiddenStill = -1; screenOffStill = -1;
            if (asleep && !shuttingDown) set(null);
            lock.notifyAll();
        }
    }

    /** Sleep between polls: the normal period while awake, {@link #ASLEEP_POLL_MS} while asleep. */
    static void pause(long awakeMs) throws InterruptedException {
        long ms = asleep ? ASLEEP_POLL_MS : awakeMs;
        if (ms <= 0) return;
        synchronized (lock) { lock.wait(ms); }
    }

    static String state() {
        if (!asleep) return "awake (polling normally)";
        return "asleep since " + new java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(new java.util.Date(asleepSince))
                + ": " + why + "; GPS off, car read every " + (ASLEEP_POLL_MS / 1000) + " s";
    }
}
