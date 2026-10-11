package com.careloop.patient.health;

import com.careloop.patient.core.reading.Metric;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** One Health Connect read permission per contract metric. The app asks only for the metrics in the patient's packs. */
public final class HealthPerms {
    private HealthPerms() {}

    public static final String READ_IN_BACKGROUND = "android.permission.health.READ_HEALTH_DATA_IN_BACKGROUND";

    private static final Map<String, String> BY_METRIC = new LinkedHashMap<>();
    static {
        BY_METRIC.put(Metric.BLOOD_GLUCOSE, "android.permission.health.READ_BLOOD_GLUCOSE");
        BY_METRIC.put(Metric.BLOOD_PRESSURE, "android.permission.health.READ_BLOOD_PRESSURE");
        BY_METRIC.put(Metric.WEIGHT, "android.permission.health.READ_WEIGHT");
        BY_METRIC.put(Metric.OXYGEN_SATURATION, "android.permission.health.READ_OXYGEN_SATURATION");
        BY_METRIC.put(Metric.HEART_RATE, "android.permission.health.READ_HEART_RATE");
        BY_METRIC.put(Metric.RESTING_HEART_RATE, "android.permission.health.READ_RESTING_HEART_RATE");
        BY_METRIC.put(Metric.STEPS, "android.permission.health.READ_STEPS");
        BY_METRIC.put(Metric.RESPIRATORY_RATE, "android.permission.health.READ_RESPIRATORY_RATE");
        BY_METRIC.put(Metric.SLEEP_SESSION, "android.permission.health.READ_SLEEP");
    }

    /** The read permission for a contract metric, or null for an unknown metric. */
    public static String forMetric(String metric) { return BY_METRIC.get(Metric.normalize(metric)); }

    /** What to ask for after enroll: one read per pack metric, then background reading. */
    public static String[] request(Collection<String> metrics) {
        List<String> out = new ArrayList<>();
        for (String m : metrics) {
            String p = forMetric(m);
            if (p != null && !out.contains(p)) out.add(p);
        }
        out.add(READ_IN_BACKGROUND);
        return out.toArray(new String[0]);
    }

    /** Every Health Connect permission the app declares, for the revoke at Stop sharing. */
    public static List<String> allDeclared() {
        List<String> out = new ArrayList<>(BY_METRIC.values());
        out.add(READ_IN_BACKGROUND);
        return Collections.unmodifiableList(out);
    }
}
