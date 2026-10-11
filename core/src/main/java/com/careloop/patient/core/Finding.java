package com.careloop.patient.core;

import java.time.LocalDate;

/** A rule result computed on the phone. Care-team facing; detail text is ASCII. */
public final class Finding {
    public static final String RHR_UP_STEPS_DOWN   = "RHR_UP_STEPS_DOWN";
    public static final String RHR_ABOVE_BASELINE  = "RHR_ABOVE_BASELINE";
    public static final String RR_ABOVE_BASELINE   = "RR_ABOVE_BASELINE";
    public static final String SPO2_LOW_NIGHT      = "SPO2_LOW_NIGHT";
    public static final String STEP_GOAL_MISSED_3D = "STEP_GOAL_MISSED_3D";
    public static final String SLEEP_FRAGMENTED    = "SLEEP_FRAGMENTED";
    public static final String WEIGHT_GAIN  = "WEIGHT_GAIN";
    public static final String BP_VERY_HIGH = "BP_VERY_HIGH";
    public static final String BP_LOW       = "BP_LOW";
    public static final String DOSES_MISSED = "DOSES_MISSED";

    public static final int INFO = 1;
    public static final int WATCH = 2;
    public static final int ALERT = 3;

    public final LocalDate date;
    public final String code;
    public final int severity;
    public final double value;
    public final String detail;

    public Finding(LocalDate date, String code, int severity, double value, String detail) {
        this.date = date;
        this.code = code;
        this.severity = severity;
        this.value = value;
        this.detail = detail;
    }

    /** Findings that ask the patient for a symptom check-in. */
    public static boolean promptsCheckIn(String code) {
        return RHR_UP_STEPS_DOWN.equals(code) || RR_ABOVE_BASELINE.equals(code) || SPO2_LOW_NIGHT.equals(code)
                || WEIGHT_GAIN.equals(code) || BP_LOW.equals(code) || BP_VERY_HIGH.equals(code);
    }
}
