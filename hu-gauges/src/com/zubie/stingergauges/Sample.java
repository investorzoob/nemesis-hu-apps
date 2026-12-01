package com.zubie.stingergauges;

import java.util.Arrays;

/** One poll of every channel. val = display units, raw = what the car service returned. */
public final class Sample {
    public final double[] val = new double[Sig.COUNT];
    public final double[] raw = new double[Sig.COUNT];
    public final boolean[] ok = new boolean[Sig.COUNT];
    public final String[] via = new String[Sig.COUNT];
    public void reset() {
        Arrays.fill(val, Double.NaN);
        Arrays.fill(raw, Double.NaN);
        Arrays.fill(ok, false);
        Arrays.fill(via, null);
    }
}
