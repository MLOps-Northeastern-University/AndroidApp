package com.careloop.patient.core.summary;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** How a value compares with the patient's own usual. Descriptive only: no judgement of good or bad. */
public final class Compare {
    private Compare() {}

    public static final int UNKNOWN = 0;
    public static final int LESS = 1;
    public static final int SAME = 2;
    public static final int MORE = 3;

    /** The usual is only given with at least this many earlier days. */
    public static final int MIN_DAYS = 3;

    public static int of(double value, Double usual, double tolerance) {
        if (usual == null) return UNKNOWN;
        if (Math.abs(value - usual) <= tolerance) return SAME;
        return value < usual ? LESS : MORE;
    }

    /** The median, or null with fewer than MIN_DAYS values. */
    public static Double usual(List<? extends Number> values) {
        if (values.size() < MIN_DAYS) return null;
        List<Double> v = new ArrayList<>();
        for (Number n : values) v.add(n.doubleValue());
        Collections.sort(v);
        int n = v.size();
        return n % 2 == 1 ? v.get(n / 2) : (v.get(n / 2 - 1) + v.get(n / 2)) / 2.0;
    }
}
