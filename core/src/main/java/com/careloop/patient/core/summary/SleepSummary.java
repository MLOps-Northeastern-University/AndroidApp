package com.careloop.patient.core.summary;

import com.careloop.patient.core.reading.Metric;
import com.careloop.patient.core.reading.Reading;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * The most recent finished night, from the sleep sessions the app already read: time asleep, the stages,
 * wake-ups, and how they compare with the patient's own usual (the median of up to 7 earlier nights). It
 * describes; it does not score or judge the night. A night still in progress has no session yet, so before
 * waking up this is the night before.
 */
public final class SleepSummary {
    /** Within this, time asleep counts as "about your usual". */
    public static final double SAME_ASLEEP_MIN = 30;
    public static final double SAME_DEEP_MIN = 15;
    /** Sessions that ended longer ago than this are not shown; the data check reports missing data instead. */
    static final Duration RECENT = Duration.ofHours(48);
    static final int USUAL_NIGHTS = 7;
    /** A session at least this long is a night's sleep; a shorter one is a nap and is left out of the night. */
    static final Duration MAIN_SLEEP = Duration.ofHours(3);

    public final Instant start;
    public final Instant end;
    public final int asleepMin;
    public final int deepMin;
    public final int lightMin;
    public final int remMin;
    public final int awakeMin;
    public final Integer wakeCount;
    public final Double usualAsleepMin;   // null with fewer than 3 earlier nights
    public final Double usualDeepMin;

    private SleepSummary(Reading r, Double usualAsleep, Double usualDeep) {
        this.start = r.start();
        this.end = r.time;
        this.deepMin = minutes(r, "deep");
        this.lightMin = minutes(r, "light");
        this.remMin = minutes(r, "rem");
        this.awakeMin = minutes(r, "awake");
        this.asleepMin = deepMin + lightMin + remMin;
        this.wakeCount = r.wakeCount();
        this.usualAsleepMin = usualAsleep;
        this.usualDeepMin = usualDeep;
    }

    private static int minutes(Reading r, String stage) {
        Integer v = r.stageMinutes(stage);
        return v == null ? 0 : v;
    }

    public int asleepCompared() { return Compare.of(asleepMin, usualAsleepMin, SAME_ASLEEP_MIN); }

    public int deepCompared() { return Compare.of(deepMin, usualDeepMin, SAME_DEEP_MIN); }

    /** True when the session ended today (local time): "Last night". Otherwise the screen names its date. */
    public boolean endedOn(java.time.LocalDate day, java.time.ZoneId zone) {
        return end.atZone(zone).toLocalDate().equals(day);
    }

    /** The newest finished night from the last 48 hours, or null when there is none. Naps are left out. */
    public static SleepSummary latest(List<Reading> readings, Instant now) {
        List<Reading> sessions = nights(readings);
        Reading last = null;
        for (Reading r : sessions) {
            if (r.time.isAfter(now) || r.time.isBefore(now.minus(RECENT))) continue;
            if (last == null || r.time.isAfter(last.time)) last = r;
        }
        if (last == null) return null;
        List<Integer> asleep = new ArrayList<>();
        List<Integer> deep = new ArrayList<>();
        sessions.sort((a, b) -> b.time.compareTo(a.time));
        for (Reading r : sessions) {
            if (!r.time.isBefore(last.start()) || asleep.size() == USUAL_NIGHTS) continue;
            asleep.add(minutes(r, "deep") + minutes(r, "light") + minutes(r, "rem"));
            deep.add(minutes(r, "deep"));
        }
        return new SleepSummary(last, Compare.usual(asleep), Compare.usual(deep));
    }

    /** Sleep sessions with a start, naps included, newest last. */
    static List<Reading> sessions(List<Reading> readings) {
        List<Reading> out = new ArrayList<>();
        for (Reading r : readings) if (Metric.SLEEP_SESSION.equals(r.metric) && r.start() != null) out.add(r);
        out.sort((a, b) -> a.time.compareTo(b.time));
        return out;
    }

    /**
     * The sessions that are a night's sleep (at least 3 hours), newest last. An afternoon nap is not "last
     * night", does not start the day, and is not one of the earlier nights.
     */
    static List<Reading> nights(List<Reading> readings) {
        List<Reading> out = new ArrayList<>();
        for (Reading r : sessions(readings)) {
            if (Duration.between(r.start(), r.time).compareTo(MAIN_SLEEP) >= 0) out.add(r);
        }
        return out;
    }
}
