package com.zubie.stingergauges;

/**
 * Simulated 2022 Stinger 3.3TT for demo mode: 8-speed automatic, official torque plateau (376 lb-ft),
 * drag and rolling resistance that match the dyno defaults, a 70 s drive cycle (light, launch, braking,
 * cruise, corners) and an optional dyno pull held in one gear. Drive mode goes SPORT for the launch and
 * COMFORT for the cruise, so the auto theme swap can be seen. Speed is quantized to 0.5 km/h like the head unit's.
 * This is a demo model, not a measured Stinger dyno.
 */
public final class DemoSource implements Source {
    static final double[] RATIOS = { 3.665, 2.396, 1.610, 1.190, 1.000, 0.826, 0.643, 0.556 };
    static final double FINAL = 3.538, TIRE_IN = 26.0, MASS_KG = 4029 * 0.45359237, CD = 0.30, AREA = 2.14, CRR = 0.012;

    private double ct, speedMs, odo = 14823.4 / Sig.KMH_TO_MPH, pedal, brake, steer, shiftCut, gpsMph = Double.NaN, gpsT;
    private long last = System.currentTimeMillis();
    private int gear = 1, prnd = Sig.GEAR_P, mode = 2;
    // dyno pull override
    private volatile int pullGear;
    private int pullPhase; // 0 none, 1 settle, 2 WOT, 3 lift
    private double phaseT;

    @Override public String name() { return "Demo (simulated car)"; }
    @Override public String services() { return "Demo mode: no car services used\ndrive mode: simulated (SPORT launch, COMFORT cruise)\nGPS: simulated 1 Hz"; }

    /** Demo only: roll in the given gear, then floor it to the rev limit, then lift. */
    public void requestPull(int g) { pullGear = Math.max(1, Math.min(8, g)); pullPhase = 1; phaseT = 0; }
    public void cancelPull() { pullPhase = 0; }

    static double rpmFor(double ms, int g) { return ms / (TIRE_IN * 0.0254 / 2) * RATIOS[g - 1] * FINAL * 60 / (2 * Math.PI); }

    static double torqueLbft(double rpm) {
        if (rpm < 1300) return 250 + (rpm - 800) / 500 * 126;
        if (rpm <= 4500) return 376;
        return 376 - (rpm - 4500) / 2000 * 81;
    }

    @Override public void poll(Sample s, Calib cal) {
        long now = System.currentTimeMillis();
        double dt = Math.min(0.2, (now - last) / 1000.0);
        last = now;
        double tp, tb = 0, ts;
        boolean holdGear = false;
        if (pullPhase > 0) {
            phaseT += dt; holdGear = true; prnd = Sig.GEAR_D; mode = 2;
            double startMs = 1700.0 / rpmFor(1, pullGear); // speed at 1700 rpm in that gear
            if (pullPhase == 1) {
                gear = pullGear;
                tp = speedMs < startMs ? 35 : 8; tb = speedMs > startMs + 1 ? 15 : 0;
                if (phaseT > 3 && Math.abs(speedMs - startMs) < 1.0) { pullPhase = 2; phaseT = 0; }
            } else if (pullPhase == 2) {
                tp = 100; gear = pullGear;
                if (rpmFor(speedMs, gear) >= 6750) { pullPhase = 3; phaseT = 0; }
            } else { tp = 0; tb = 10; if (phaseT > 2.5) { pullPhase = 0; holdGear = false; } }
            ts = 2 * Math.sin(ct);
        } else {
            ct += dt;
            double cyc = ct % 70.0;
            if (cyc < 4) { tp = 0; tb = 30; prnd = Sig.GEAR_D; mode = 2; }       // waiting at a light, Sport
            else if (cyc < 18) { tp = 100; }                                     // launch
            else if (cyc < 26) { tp = 0; tb = 55; }                              // brake down
            else if (cyc < 50) { tp = 26 + 10 * Math.sin(ct * 0.7); mode = 1; } // cruise in Comfort
            else if (cyc < 58) { tp = 20; }
            else { tp = 0; tb = speedMs > 1 ? 35 : 20; }
            ts = (cyc > 30 && cyc < 48) ? 90 * Math.sin(ct * 0.45) : 4 * Math.sin(ct);
        }
        pedal += (tp - pedal) * Math.min(1, dt * 8);
        brake += (tb - brake) * Math.min(1, dt * 6);
        steer += (ts - steer) * Math.min(1, dt * 3);
        // automatic gearbox
        if (!holdGear) {
            double rpm = rpmFor(speedMs, gear);
            double up = pedal > 85 ? 6500 : 1700 + pedal * 25;
            if (gear < 8 && rpm > up && speedMs > 2) { gear++; shiftCut = 0.25; }
            else if (gear > 1 && rpm < 1100) gear--;
            else if (gear > 1 && pedal > 90 && rpmFor(speedMs, gear - 1) < 5600) { gear--; shiftCut = 0.2; }
            if (speedMs < 0.5 && pedal < 5) gear = 1;
        }
        double rpm = Math.max(rpmFor(speedMs, gear), pedal > 50 && gear == 1 ? 2600 : 750);
        double teNm = torqueLbft(rpm) * 1.3558 * pedal / 100.0 * (shiftCut > 0 ? 0.25 : 1);
        if (shiftCut > 0) shiftCut -= dt;
        double fWheel = teNm * RATIOS[gear - 1] * FINAL * 0.85 / (TIRE_IN * 0.0254 / 2);
        fWheel = Math.min(fWheel, 0.95 * MASS_KG * 9.81);
        if (rpm > 6800) fWheel = 0;
        double drag = 0.5 * 1.204 * CD * AREA * speedMs * speedMs + (speedMs > 0.1 ? CRR * MASS_KG * 9.81 : 0);
        double a = (fWheel - drag) / MASS_KG - brake / 100.0 * 9.0 - (pedal < 3 && speedMs > 1 ? 0.4 : 0);
        if (speedMs <= 0 && a < 0) a = 0;
        speedMs = Math.max(0, speedMs + a * dt);
        odo += speedMs * dt / 1000.0;
        double kmh = speedMs * 3.6;
        double quant = Math.round(kmh * 2) / 2.0; // head unit speed comes in 0.5 km/h steps
        set(s, Sig.SPEED, quant, "demo", quant * Sig.KMH_TO_MPH);
        set(s, Sig.PEDAL, pedal, "demo", cal.pedalPct(pedal));
        set(s, Sig.BRAKE, brake * 0.8, "demo", cal.brakePct(brake * 0.8));
        set(s, Sig.STEER, steer * 10, "demo", steer);
        set(s, Sig.GEAR, prnd, "demo", prnd);
        set(s, Sig.PBRAKE, 0, "demo", 0);
        set(s, Sig.DMODE, mode, "demo", mode);
        set(s, Sig.ODO, odo, "demo", odo * Sig.KMH_TO_MPH);
        set(s, Sig.OUTTEMP, 58, "demo", 58);
        set(s, Sig.BAT12, 86, "demo", 86);
        gpsT += dt;
        if (gpsT >= 1.0) { gpsT = 0; gpsMph = kmh * Sig.KMH_TO_MPH + (Math.random() - 0.5) * 0.4; }
        if (!Double.isNaN(gpsMph)) set(s, Sig.GPS, gpsMph, "demo", Math.max(0, gpsMph));
    }

    private static void set(Sample s, int ch, double raw, String via, double v) {
        s.raw[ch] = raw; s.val[ch] = v; s.ok[ch] = true; s.via[ch] = via;
    }

    @Override public void close() { }
}
