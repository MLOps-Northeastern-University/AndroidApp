package com.careloop.patient.core.model;

import java.time.Duration;
import java.time.Instant;

/** When a model output becomes a nudge: at or over the model's threshold, at most once per cooldown. */
public final class NudgePolicy {
    private NudgePolicy() {}

    public static final Duration COOLDOWN = Duration.ofHours(2);

    public static boolean shouldNudge(float[] output, double nudgeAbove, Instant lastNudge, Instant now) {
        if (output == null || output.length == 0 || Float.isNaN(output[0]) || output[0] < nudgeAbove) return false;
        return lastNudge == null || !now.isBefore(lastNudge.plus(COOLDOWN));
    }
}
