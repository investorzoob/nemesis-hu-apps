package com.zubie.stingergauges;

import java.util.Locale;

/** Channel table. Indices are stable (used in saved layouts); CSV columns are matched by name. */
public final class Sig {
    private Sig() { }
    public static final double KMH_TO_MPH = 0.621371;

    public static final int SPEED = 0, PEDAL = 1, BRAKE = 2, STEER = 3, GLONG = 4, GLAT = 5, GEAR = 6,
            PBRAKE = 7, DMODE = 8, ODO = 9, OUTTEMP = 10, BAT12 = 11, TRIP = 12, WHP = 13, GPS = 14, COUNT = 15;
    /** Channels read from the head unit (the rest are derived). */
    public static final int[] CAR = { SPEED, PEDAL, BRAKE, STEER, GEAR, PBRAKE, DMODE, ODO, OUTTEMP, BAT12, GPS };

    public static final String[] NAME = { "Speed", "Throttle pedal", "Brake pressure", "Steering angle",
            "Accel (long.)", "Lateral g (est.)", "Gear", "Parking brake", "Drive mode", "Odometer",
            "Outside temp", "12V charge", "Trip distance", "Power (est. whp)", "GPS speed" };
    public static final String[] SHORT = { "SPEED", "PEDAL", "BRAKE", "STEER", "LONG G", "LAT G", "GEAR",
            "P-BRAKE", "MODE", "ODO", "OUT", "12V", "TRIP", "POWER", "GPS" };
    public static final String[] UNIT = { "mph", "%", "%", "°", "g", "g", "", "", "", "mi", "°F", "%", "mi", "whp", "mph" };
    public static final double[] MIN = { 0, 0, 0, -540, -1.2, -1.2, 0, 0, 0, 0, -20, 0, 0, 0, 0 };
    public static final double[] MAX = { 160, 100, 100, 540, 1.2, 1.2, 9, 1, 9, 200000, 120, 100, 100, 450, 160 };
    public static final double[] WARN = { 130, 95, 90, 450, 0.9, 0.9, Double.NaN, Double.NaN, Double.NaN, Double.NaN, 100, Double.NaN, Double.NaN, Double.NaN, 130 };
    public static final int[] DEC = { 0, 0, 0, 0, 2, 2, 0, 0, 0, 0, 0, 0, 1, 0, 0 };
    /** CSV column names. */
    public static final String[] CSV = { "speed_mph", "pedal_pct", "brake_pct", "steer_deg", "long_g", "lat_g",
            "gear", "parking_brake", "drive_mode", "odometer_mi", "outside_f", "batt12_pct", "trip_mi", "est_whp", "gps_mph" };
    /** Channels whose value is a state, drawn as text rather than on a scale. */
    public static boolean isState(int ch) { return ch == GEAR || ch == PBRAKE || ch == DMODE || ch == ODO || ch == TRIP; }

    public static final int GEAR_P = 0, GEAR_R = 1, GEAR_N = 2, GEAR_D = 3, GEAR_UNKNOWN = 9;

    /** CAN gear nibble (legacy P0 D5 N6 R7 or cluster P0 R1 N2 D3) to P/R/N/D. */
    static int gearCode(int raw, Double pStatus) {
        if (pStatus != null && pStatus == 1) return GEAR_P;
        switch (raw) {
            case 0: return GEAR_P;
            case 1: case 7: return GEAR_R;
            case 2: case 6: return GEAR_N;
            case 3: case 5: return GEAR_D;
            default: return raw >= 10 && raw <= 18 ? raw : GEAR_UNKNOWN; // manual-mode gear numbers if a firmware sends them
        }
    }

    /**
     * BCMConstants.DriveMode as pushed by IBCMListener.onDriveModeChanged: 0 DEFAULT, 1 NORMAL, 2 SPORT,
     * 3 ECO, 4 SNOW (proven on EV6/Ioniq 5). US Stinger manuals also call NORMAL "Comfort". Higher values
     * are not documented; a Stinger may use them for Sport+, Custom or Smart, so they are shown as
     * numbers until mapped on this car.
     */
    public static String modeName(int m) {
        switch (m) {
            case 0: return "DEFAULT"; case 1: return "COMFORT"; case 2: return "SPORT"; case 3: return "ECO"; case 4: return "SNOW";
            default: return m < 0 ? "—" : "MODE " + m;
        }
    }

    public static String format(int ch, double v) {
        if (Double.isNaN(v)) return "—";
        switch (ch) {
            case GEAR:
                int g = (int) v;
                if (g == GEAR_P) return "P"; if (g == GEAR_R) return "R"; if (g == GEAR_N) return "N"; if (g == GEAR_D) return "D";
                if (g >= 10 && g <= 18) return "M" + (g - 10);
                return "?";
            case PBRAKE: return v >= 0.5 ? "ON" : "OFF";
            case DMODE: return modeName((int) Math.round(v));
            default:
                return String.format(Locale.US, "%." + DEC[ch] + "f", v);
        }
    }
}
