package com.careloop.patient.core.api;

/** The push types the API sends. A push carries only a type (and sometimes a version), never health data. */
public final class Push {
    private Push() {}

    public static final String CARE_PLAN_CHANGED = "care_plan_changed";
    public static final String NEW_MESSAGE = "new_message";
    public static final String CHECKIN_REQUESTED = "checkin_requested";
    public static final String MODEL_AVAILABLE = "model_available";
    public static final String LAB_ADDED = "lab_added";
    public static final String ENROLLMENT_ENDED = "enrollment_ended";

    public static boolean isKnown(String type) {
        return CARE_PLAN_CHANGED.equals(type) || NEW_MESSAGE.equals(type) || CHECKIN_REQUESTED.equals(type)
                || MODEL_AVAILABLE.equals(type) || LAB_ADDED.equals(type) || ENROLLMENT_ENDED.equals(type);
    }
}
