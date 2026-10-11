package com.careloop.patient.core;

public final class CheckInTriage {
    private CheckInTriage() {}

    public static final int UNSET = -1;

    public static final int TIRED_SAME = 0, TIRED_MORE = 1, TIRED_MUCH = 2;
    public static final int BREATH_NO = 0, BREATH_WALKING = 1, BREATH_REST = 2;
    public static final int SWELL_NO = 0, SWELL_YES = 1;
    public static final int INCISION_OK = 0, INCISION_RED = 1;

    public static final int OUTCOME_ROUTINE = 0;
    public static final int OUTCOME_CALL_TODAY = 1;
    public static final int OUTCOME_EMERGENCY = 2;

    public static final int BANNER_NONE = 0;
    public static final int BANNER_EMERGENCY = 1;
    public static final int BANNER_INFECTION = 2;

    /** All four answers required. Use INCISION_OK when the care plan has no incision. */
    public static int evaluate(int tired, int breath, int swell, int incision) {
        check(tired, 2, "tired"); check(breath, 2, "breath");
        check(swell, 1, "swell"); check(incision, 1, "incision");
        if (breath == BREATH_REST) return OUTCOME_EMERGENCY;
        if (tired == TIRED_MUCH || breath == BREATH_WALKING || swell == SWELL_YES || incision == INCISION_RED) {
            return OUTCOME_CALL_TODAY;
        }
        return OUTCOME_ROUTINE;
    }

    /** Live banner while answering. UNSET values are allowed. Emergency wins over infection. */
    public static int banner(int breath, int incision) {
        if (breath == BREATH_REST) return BANNER_EMERGENCY;
        if (incision == INCISION_RED) return BANNER_INFECTION;
        return BANNER_NONE;
    }

    public static final int BANNER_DIZZY = 3;

    private static int get(java.util.Map<String, Integer> a, String id) {
        Integer v = a.get(id);
        return v == null ? UNSET : v;
    }

    /** Map-based triage for v2 questions. Every key present must be in range. Missing keys are not asked. */
    public static int evaluate(java.util.Map<String, Integer> a) {
        for (java.util.Map.Entry<String, Integer> e : a.entrySet()) {
            int max = CheckInQuestions.maxValue(e.getKey());
            if (e.getValue() == null || e.getValue() < 0 || e.getValue() > max) {
                throw new IllegalArgumentException(e.getKey() + " out of range");
            }
        }
        if (get(a, CheckInQuestions.BREATH) == BREATH_REST) return OUTCOME_EMERGENCY;
        if (get(a, CheckInQuestions.TIRED) == TIRED_MUCH
                || get(a, CheckInQuestions.BREATH) == BREATH_WALKING
                || get(a, CheckInQuestions.SWELLING) == SWELL_YES
                || get(a, CheckInQuestions.INCISION) == INCISION_RED
                || get(a, CheckInQuestions.DIZZINESS) == 2
                || get(a, CheckInQuestions.FEVER) == 1
                || get(a, CheckInQuestions.PAIN) >= 8) {
            return OUTCOME_CALL_TODAY;
        }
        return OUTCOME_ROUTINE;
    }

    /** Live banner while answering. Unanswered keys may be missing. Emergency wins, then infection, then dizzy. */
    public static int banner(java.util.Map<String, Integer> a, boolean hasIncision) {
        if (get(a, CheckInQuestions.BREATH) == BREATH_REST) return BANNER_EMERGENCY;
        if (get(a, CheckInQuestions.INCISION) == INCISION_RED
                || (hasIncision && get(a, CheckInQuestions.FEVER) == 1)) return BANNER_INFECTION;
        if (get(a, CheckInQuestions.DIZZINESS) == 2) return BANNER_DIZZY;
        return BANNER_NONE;
    }

    private static void check(int v, int max, String name) {
        if (v < 0 || v > max) throw new IllegalArgumentException(name + " out of range: " + v);
    }
}
