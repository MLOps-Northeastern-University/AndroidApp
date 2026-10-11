package com.careloop.patient.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class Stats {
    private Stats() {}

    /** Callers never pass null elements. */
    public static Double mean(List<Double> xs) {
        if (xs == null || xs.isEmpty()) return null;
        double s = 0.0;
        for (double x : xs) s += x;
        return s / xs.size();
    }

    public static Double min(List<Double> xs) {
        if (xs == null || xs.isEmpty()) return null;
        double m = Double.POSITIVE_INFINITY;
        for (double x : xs) m = Math.min(m, x);
        return m;
    }

    /** Nearest-rank percentile. p in [0, 100]. */
    public static Double percentile(List<Double> xs, double p) {
        if (xs == null || xs.isEmpty()) return null;
        if (p < 0.0 || p > 100.0) throw new IllegalArgumentException("p out of range: " + p);
        List<Double> s = new ArrayList<>(xs);
        Collections.sort(s);
        int rank = (int) Math.ceil(p / 100.0 * s.size());
        int idx = Math.max(0, Math.min(s.size() - 1, rank - 1));
        return s.get(idx);
    }
}
