package com.careloop.patient.health;

import java.util.Arrays;
import java.util.List;

public final class HealthPerms {
    private HealthPerms() {}

    public static final String READ_STEPS = "android.permission.health.READ_STEPS";
    public static final String READ_DISTANCE = "android.permission.health.READ_DISTANCE";
    public static final String READ_HEART_RATE = "android.permission.health.READ_HEART_RATE";
    public static final String READ_RESTING_HEART_RATE = "android.permission.health.READ_RESTING_HEART_RATE";
    public static final String READ_OXYGEN_SATURATION = "android.permission.health.READ_OXYGEN_SATURATION";
    public static final String READ_RESPIRATORY_RATE = "android.permission.health.READ_RESPIRATORY_RATE";
    public static final String READ_SLEEP = "android.permission.health.READ_SLEEP";
    public static final String READ_VO2_MAX = "android.permission.health.READ_VO2_MAX";
    public static final String READ_WEIGHT = "android.permission.health.READ_WEIGHT";
    public static final String READ_BLOOD_PRESSURE = "android.permission.health.READ_BLOOD_PRESSURE";
    public static final String READ_IN_BACKGROUND = "android.permission.health.READ_HEALTH_DATA_IN_BACKGROUND";
    public static final String READ_MEDICAL_DATA_MEDICATIONS = "android.permission.health.READ_MEDICAL_DATA_MEDICATIONS";

    /** Requested together in one Health Connect dialog. */
    public static String[] requestArray() {
        return new String[] {
                READ_STEPS, READ_DISTANCE, READ_HEART_RATE, READ_RESTING_HEART_RATE,
                READ_OXYGEN_SATURATION, READ_RESPIRATORY_RATE, READ_SLEEP, READ_VO2_MAX,
                READ_WEIGHT, READ_BLOOD_PRESSURE,
                READ_IN_BACKGROUND, READ_MEDICAL_DATA_MEDICATIONS
        };
    }

    public static List<String> allRead() { return Arrays.asList(requestArray()); }
}
