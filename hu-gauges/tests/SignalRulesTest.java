/**
 * Host-side checks for the 0.12 outside-temp and 12V SoC rules. No Android classes.
 * Run: javac + java (see build or the PR notes).
 */
public final class SignalRulesTest {
    static int fails;

    public static void main(String[] args) {
        // dumpsys on the car: mAmbientTempF 59.0, state 65535 (0xffff) = normal
        check("59 F state 65535", validF(59.0, 65535));
        check("15 C -> F", validC(15.0, 65535));
        check("reject 100000", !validF(100000, 65535));
        check("reject state 255", !validF(59.0, 255));
        check("reject state 0xfe", !validC(15.0, 0xfe));
        check("reject -40 F (stock hides it)", !validF(-40, 65535));
        check("accept missing state", validF(59.0, null));
        check("reject 140 F", !validF(140, null));

        check("soc 86", socOk(86.0));
        check("soc 0", socOk(0.0));
        check("soc 100", socOk(100.0));
        check("reject -1", !socOk(-1.0));
        check("reject 255", !socOk(255.0));
        check("reject null", !socOk(null));
        check("getSocStatus is not a SoC source", !socFallback("getSocStatus"));
        check("getBatSoc_M is a SoC source", socFallback("getBatSoc_M"));
        check("getBatSocSegment is a SoC source", socFallback("getBatSocSegment"));
        check("hscan getBatSoc is a SoC source", socFallback("getBatSoc"));

        if (fails > 0) {
            System.err.println(fails + " check(s) failed");
            System.exit(1);
        }
        System.out.println("SignalRulesTest: all checks passed");
    }

    static boolean validF(double v, Integer state) {
        if (Double.isNaN(v) || v <= -40 || v >= 140 || v == 100000) return false;
        return stateOk(state);
    }
    static boolean validC(double v, Integer state) {
        if (Double.isNaN(v) || v <= -40 || v >= 60 || v == 100000) return false;
        return stateOk(state);
    }
    static boolean stateOk(Integer state) {
        if (state == null) return true;
        int s = state.intValue();
        return s != 0xff && s != 0xfe && s != 255 && s != 254;
    }
    static boolean socOk(Double v) { return v != null && v >= 0 && v <= 100; }
    /** Percentage sources only. getSocStatus is a flag and must never fill 12V charge. */
    static boolean socFallback(String getter) {
        return "getBatSoc".equals(getter) || "getBatSoc_M".equals(getter) || "getBatSocSegment".equals(getter);
    }

    static void check(String name, boolean ok) {
        if (!ok) { System.err.println("FAIL " + name); fails++; }
        else System.out.println("ok   " + name);
    }
}
