package com.zubie.stingergauges;

/**
 * Read-only "launch ready" status for a 2022 Kia Stinger.
 * Stock launch control is a pedal procedure (Sport mode, traction control off,
 * firm brake, then throttle). The stock HU has no arm/activate button, and
 * ISystemService/BCM expose no launch setter that the stock UI uses.
 * This never sends a command.
 */
final class LaunchReady {
    private LaunchReady() { }

    static final class Snapshot {
        boolean speedOk, sportOk, brakeOk, stopped;
        boolean readyExceptTcs; // speed + sport + brake, TCS unknown
        String speedLine, modeLine, brakeLine, throttleLine, tcsLine, verdict;
        int mode;
        double mph, brake, throttle;
    }

    static Snapshot evaluate() {
        Snapshot s = new Snapshot();
        s.mph = Hub.ok[Sig.SPEED] ? Hub.now[Sig.SPEED] : Double.NaN;
        s.brake = Hub.ok[Sig.BRAKE] ? Hub.now[Sig.BRAKE] : Double.NaN;
        s.throttle = Hub.ok[Sig.PEDAL] ? Hub.now[Sig.PEDAL] : Double.NaN;
        s.mode = BcmDriveMode.poll();
        if (s.mode < 0 && Hub.ok[Sig.DMODE]) s.mode = (int) Math.round(Hub.now[Sig.DMODE]);

        s.stopped = !Double.isNaN(s.mph) && s.mph <= 1.0;
        s.speedOk = s.stopped;
        s.sportOk = s.mode == 2; // BCM DriveMode SPORT (Sport+ is not in the documented 0-4 enum)
        s.brakeOk = !Double.isNaN(s.brake) && s.brake >= 25;

        s.speedLine = Double.isNaN(s.mph) ? "Speed  —" : String.format(java.util.Locale.US, "Speed  %.0f mph  %s", s.mph, s.speedOk ? "OK" : "need 0 mph");
        String modeName = s.mode < 0 ? "not yet (turn the knob once)" : Sig.modeName(s.mode);
        s.modeLine = "Drive mode  " + modeName + (s.sportOk ? "  OK" : "  need SPORT");
        s.brakeLine = Double.isNaN(s.brake) ? "Brake  —" : String.format(java.util.Locale.US, "Brake  %.0f  %s", s.brake, s.brakeOk ? "OK" : "need firm brake");
        s.throttleLine = Double.isNaN(s.throttle) ? "Throttle  —" : String.format(java.util.Locale.US, "Throttle  %.0f%%", s.throttle);
        s.tcsLine = "ESC / TCS  not reported by this HU  — confirm TCS is off on the car";

        s.readyExceptTcs = s.speedOk && s.sportOk && s.brakeOk;
        if (s.readyExceptTcs)
            s.verdict = "READY — confirm TCS is off, then add throttle (no HU arm)";
        else
            s.verdict = "NOT READY";
        return s;
    }
}
