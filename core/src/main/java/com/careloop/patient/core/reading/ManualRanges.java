package com.careloop.patient.core.reading;

/** Plausible ranges for typed readings. Values outside them are refused on the phone with a plain message. */
public final class ManualRanges {
    private ManualRanges() {}

    public static final double GLUCOSE_MIN = 20, GLUCOSE_MAX = 600;     // mg/dL
    public static final double WEIGHT_MIN = 25, WEIGHT_MAX = 350;       // kg
    public static final int SYSTOLIC_MIN = 60, SYSTOLIC_MAX = 260;      // mmHg
    public static final int DIASTOLIC_MIN = 30, DIASTOLIC_MAX = 160;

    public static boolean glucoseOk(double mgDl) { return mgDl >= GLUCOSE_MIN && mgDl <= GLUCOSE_MAX; }

    public static boolean weightOk(double kg) { return kg >= WEIGHT_MIN && kg <= WEIGHT_MAX; }

    public static boolean systolicOk(int v) { return v >= SYSTOLIC_MIN && v <= SYSTOLIC_MAX; }

    public static boolean diastolicOk(int v) { return v >= DIASTOLIC_MIN && v <= DIASTOLIC_MAX; }
}
