package com.careloop.patient.core.model;

/** Compares dotted versions like 1.0.0 and 1.10.2, number by number. Missing parts count as 0. */
public final class AppVersion {
    private AppVersion() {}

    public static int compare(String a, String b) {
        String[] x = clean(a).split("\\.");
        String[] y = clean(b).split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int p = i < x.length ? parse(x[i]) : 0;
            int q = i < y.length ? parse(y[i]) : 0;
            if (p != q) return Integer.compare(p, q);
        }
        return 0;
    }

    public static boolean atLeast(String version, String minimum) {
        return minimum == null || minimum.isEmpty() || compare(version, minimum) >= 0;
    }

    private static String clean(String v) {
        if (v == null) return "0";
        int dash = v.indexOf('-');
        return dash >= 0 ? v.substring(0, dash) : v;
    }

    private static int parse(String s) {
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
