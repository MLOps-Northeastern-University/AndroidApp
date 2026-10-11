package com.careloop.patient.core;

import java.time.LocalTime;

public final class StepNudge {
    private StepNudge() {}

    public static final int STEPS_PER_MINUTE = 100;
    public static final LocalTime NOTIFY_FROM = LocalTime.of(15, 0);
    public static final LocalTime NOTIFY_UNTIL = LocalTime.of(20, 30);

    public static int stepsShort(long stepsToday, int goal) {
        return (int) Math.max(0L, goal - stepsToday);
    }

    /** Rounded-up walking minutes, clamped to 2..30. 0 when the goal is met. */
    public static int walkMinutes(int stepsShort) {
        if (stepsShort <= 0) return 0;
        int m = (stepsShort + STEPS_PER_MINUTE - 1) / STEPS_PER_MINUTE;
        return Math.max(2, Math.min(30, m));
    }

    /** Notify only between 15:00 inclusive and 20:30 exclusive, once per day, when short. */
    public static boolean shouldNotify(long stepsToday, int goal, LocalTime now, boolean alreadyNotifiedToday) {
        return !alreadyNotifiedToday
                && stepsShort(stepsToday, goal) > 0
                && !now.isBefore(NOTIFY_FROM)
                && now.isBefore(NOTIFY_UNTIL);
    }
}
