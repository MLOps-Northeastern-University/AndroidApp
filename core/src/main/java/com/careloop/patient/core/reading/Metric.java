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

    /**
     * A pack metric name as the app's metric name. Packs may say "sleep", and the Backend's packs use their own
     * names (glucose_mg_dl, sleep_minutes, systolic_bp, weight_kg). A name the phone cannot read, such as a model
     * output (tremor_minutes), comes back unchanged and is not known.
     */
    public static String normalize(String packMetric) {
        if (packMetric == null) return null;
        switch (packMetric) {
            case "sleep":
            case "sleep_minutes": return SLEEP_SESSION;
            case "glucose_mg_dl": return BLOOD_GLUCOSE;
            case "systolic_bp":
            case "diastolic_bp": return BLOOD_PRESSURE;
            case "weight_kg": return WEIGHT;
            default: return packMetric;
        }
    }

    public static boolean isKnown(String metric) { return ALL.contains(normalize(metric)); }

    /**
     * Pack metrics that come from the watch's wrist movement, not from Health Connect: the raw movement itself, and
     * what the server's model makes of it (the Backend's Parkinson's pack lists tremor and dyskinesia minutes). A
     * plan with one of these records the watch.
     */
    public static final String WRIST_ACCELEROMETER = "wrist_accelerometer";
    public static final List<String> FROM_WRIST_MOVEMENT = Collections.unmodifiableList(
            Arrays.asList(WRIST_ACCELEROMETER, "tremor_minutes", "dyskinesia_minutes"));

    public static boolean fromWristMovement(String packMetric) { return FROM_WRIST_MOVEMENT.contains(packMetric); }
}
