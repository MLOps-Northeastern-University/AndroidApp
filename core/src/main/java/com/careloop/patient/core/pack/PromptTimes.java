package com.careloop.patient.core.pack;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * When to ask "how has your movement been?" on its own: a few random times a day, so the answers are not all
 * from one part of the day. Each is at least an hour from any dose (a dose reminder asks then anyway) and two
 * hours from the others. The same day and seed always give the same times, so setting the alarms again
 * moves nothing.
 */
public final class PromptTimes {
    public static final int PER_DAY = 3;
    public static final Duration FROM_DOSE = Duration.ofMinutes(60);
    public static final Duration APART = Duration.ofMinutes(120);
    static final int STEP_MINUTES = 5;

    private PromptTimes() {}

    /**
     * Up to {@link #PER_DAY} times between {@code from} and {@code to} (inclusive), earliest first. Fewer when the
     * doses leave too little room.
     */
    public static List<LocalTime> pick(LocalDate day, LocalTime from, LocalTime to, List<LocalTime> doses, long seed) {
        List<LocalTime> free = new ArrayList<>();
        if (from == null || to == null || !from.isBefore(to)) return free;
        for (LocalTime t = from; !t.isAfter(to); t = t.plusMinutes(STEP_MINUTES)) {
            if (farFrom(t, doses, FROM_DOSE)) free.add(t);
            if (t.plusMinutes(STEP_MINUTES).isBefore(t)) break;   // went past midnight
        }
        Collections.shuffle(free, new Random(seed * 31 + day.toEpochDay()));
        List<LocalTime> out = new ArrayList<>();
        for (LocalTime t : free) {
            if (out.size() == PER_DAY) break;
            if (farFrom(t, out, APART)) out.add(t);
        }
        Collections.sort(out);
        return out;
    }

    private static boolean farFrom(LocalTime t, List<LocalTime> others, Duration gap) {
        for (LocalTime o : others) {
            if (Math.abs(Duration.between(o, t).toMinutes()) < gap.toMinutes()) return false;
        }
        return true;
    }
}
