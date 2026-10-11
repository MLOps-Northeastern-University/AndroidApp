package com.careloop.patient.core.reading;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** The contract's version 1 metrics and their fixed units. The phone converts to these units before upload. */
public final class Metric {
    private Metric() {}

    public static final String BLOOD_GLUCOSE = "blood_glucose";            // mg/dL, one by one
    public static final String BLOOD_PRESSURE = "blood_pressure";          // mmHg, one by one
    public static final String WEIGHT = "weight";                          // kg, one by one
    public static final String OXYGEN_SATURATION = "oxygen_saturation";    // %, one by one
    public static final String HEART_RATE = "heart_rate";                  // bpm, 15-minute buckets
    public static final String RESTING_HEART_RATE = "resting_heart_rate";  // bpm, one per day
    public static final String STEPS = "steps";                            // count, 15-minute buckets
    public static final String RESPIRATORY_RATE = "respiratory_rate";      // /min, one by one
    public static final String SLEEP_SESSION = "sleep_session";            // minutes, one per session

    public static final List<String> ALL = Collections.unmodifiableList(Arrays.asList(BLOOD_GLUCOSE, BLOOD_PRESSURE,
            WEIGHT, OXYGEN_SATURATION, HEART_RATE, RESTING_HEART_RATE, STEPS, RESPIRATORY_RATE, SLEEP_SESSION));

    public static String unit(String metric) {
        switch (metric) {
            case BLOOD_GLUCOSE: return "mg/dL";
            case BLOOD_PRESSURE: return "mmHg";
            case WEIGHT: return "kg";
            case OXYGEN_SATURATION: return "%";
            case HEART_RATE:
            case RESTING_HEART_RATE: return "bpm";
            case STEPS: return "count";
            case RESPIRATORY_RATE: return "/min";
            default: return null;
        }
    }

    /** Pack metric names may say "sleep"; the contract metric is "sleep_session". */
    public static String normalize(String packMetric) {
        return "sleep".equals(packMetric) ? SLEEP_SESSION : packMetric;
    }

    public static boolean isKnown(String metric) { return ALL.contains(normalize(metric)); }
}
