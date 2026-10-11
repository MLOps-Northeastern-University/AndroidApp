package com.careloop.patient.core.summary;

import com.careloop.patient.core.reading.Metric;
import com.careloop.patient.core.reading.Reading;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/**
 * "Your day": heart rate today while awake (lowest, highest, average), the average while asleep last night,
 * and steps so far, each next to the patient's own usual. Descriptive only.
 */
public final class DaySummary {
    public static final double SAME_HR_BPM = 3;
    /** Without a finished sleep session today, the day is taken to start here. */
    static final int DAY_STARTS_HOUR = 5;
    /** Steps within this share of the usual count as "about your usual". */
    public static final double SAME_STEPS_SHARE = 0.15;
    /** Below this many steps by now on a usual day (early morning), a comparison says nothing useful. */
    public static final double MIN_USUAL_STEPS = 200;
    static final int USUAL_DAYS = 7;

    public final Integer hrLow;          // lowest 15-minute average today while awake
    public final Integer hrHigh;         // highest single beat rate today while awake
    public final Integer hrAverage;      // today while awake, weighted by samples
    public final Integer hrAsleep;       // average during last night's sleep
    public final Double usualHrAsleep;   // median of earlier nights, or null
    public final long steps;             // today so far
    public final Double usualStepsByNow; // median of earlier days up to the same clock time, or null

    private DaySummary(Integer hrLow, Integer hrHigh, Integer hrAverage, Integer hrAsleep, Double usualHrAsleep,
                       long steps, Double usualStepsByNow) {
        this.hrLow = hrLow;
        this.hrHigh = hrHigh;
        this.hrAverage = hrAverage;
        this.hrAsleep = hrAsleep;
        this.usualHrAsleep = usualHrAsleep;
        this.steps = steps;
        this.usualStepsByNow = usualStepsByNow;
    }

    public int asleepHrCompared() {
        return hrAsleep == null ? Compare.UNKNOWN : Compare.of(hrAsleep, usualHrAsleep, SAME_HR_BPM);
    }

    public int stepsCompared() {
        if (usualStepsByNow == null || usualStepsByNow < MIN_USUAL_STEPS) return Compare.UNKNOWN;
        return Compare.of(steps, usualStepsByNow, Math.max(200, usualStepsByNow * SAME_STEPS_SHARE));
    }

    public boolean hasHeart() { return hrAverage != null || hrAsleep != null; }

    public static DaySummary of(List<Reading> readings, Instant now, ZoneId zone) {
        LocalDate today = now.atZone(zone).toLocalDate();
        Instant midnight = today.atStartOfDay(zone).toInstant();
        List<Reading> sessions = SleepSummary.sessions(readings);   // naps too: their heart rate is not "awake"
        List<Reading> nights = SleepSummary.nights(readings);

        // Heart rate today while awake: after waking up (the end of a night that ended today), or from 05:00
        // when there is none yet, so a night in progress is not counted as the day. A nap does not restart it.
        Instant awakeFrom = midnight.plus(Duration.ofHours(DAY_STARTS_HOUR));
        for (Reading s : nights) if (!s.time.isBefore(midnight) && !s.time.isAfter(now)) awakeFrom = s.time;
        Integer low = null, high = null;
        double sum = 0;
        long n = 0;
        for (Reading r : readings) {
            if (!Metric.HEART_RATE.equals(r.metric) || r.start() == null || r.value() == null) continue;
            if (r.start().isBefore(awakeFrom) || r.time.isAfter(now) || inside(r, sessions)) continue;
            int avg = (int) Math.round(r.value());
            low = low == null ? avg : Math.min(low, avg);
            int max = r.max() == null ? avg : (int) Math.round(r.max());
            high = high == null ? max : Math.max(high, max);
            long c = r.count() == null ? 1 : r.count();
            sum += r.value() * c;
            n += c;
        }
        Integer average = n == 0 ? null : (int) Math.round(sum / n);

        // Heart rate while asleep, per night: last night, and the nights before it for the usual.
        Integer asleep = null;
        List<Integer> earlier = new ArrayList<>();
        SleepSummary last = SleepSummary.latest(readings, now);
        for (int i = nights.size() - 1; i >= 0; i--) {
            Reading s = nights.get(i);
            Integer a = averageIn(readings, s.start(), s.time);
            if (a == null) continue;
            if (last != null && s.time.equals(last.end)) asleep = a;
            else if (last == null || s.time.isBefore(last.start)) {
                if (earlier.size() < USUAL_DAYS) earlier.add(a);
            }
        }

        // Steps today, and on earlier days up to the same clock time (not the same time since midnight, which is
        // an hour off on a daylight saving day).
        LocalTime clock = now.atZone(zone).toLocalTime();
        long steps = stepsBetween(readings, midnight, now);
        List<Long> usual = new ArrayList<>();
        for (int d = 1; d <= USUAL_DAYS; d++) {
            LocalDate day = today.minusDays(d);
            Instant dayStart = day.atStartOfDay(zone).toInstant();
            Instant dayEnd = day.plusDays(1).atStartOfDay(zone).toInstant();
            if (!hasSteps(readings, dayStart, dayEnd)) continue;
            usual.add(stepsBetween(readings, dayStart, day.atTime(clock).atZone(zone).toInstant()));
        }
        return new DaySummary(low, high, average, asleep, Compare.usual(earlier), steps, Compare.usual(usual));
    }

    private static boolean inside(Reading bucket, List<Reading> sessions) {
        for (Reading s : sessions) {
            if (!bucket.start().isBefore(s.start()) && !bucket.time.isAfter(s.time)) return true;
        }
        return false;
    }

    private static Integer averageIn(List<Reading> readings, Instant from, Instant to) {
        double sum = 0;
        long n = 0;
        for (Reading r : readings) {
            if (!Metric.HEART_RATE.equals(r.metric) || r.start() == null || r.value() == null) continue;
            if (r.start().isBefore(from) || r.time.isAfter(to)) continue;
            long c = r.count() == null ? 1 : r.count();
            sum += r.value() * c;
            n += c;
        }
        return n == 0 ? null : (int) Math.round(sum / n);
    }

    private static long stepsBetween(List<Reading> readings, Instant from, Instant to) {
        long sum = 0;
        for (Reading r : readings) {
            if (Metric.STEPS.equals(r.metric) && r.value() != null && r.time.isAfter(from) && !r.time.isAfter(to)) {
                sum += r.value().longValue();
            }
        }
        return sum;
    }

    private static boolean hasSteps(List<Reading> readings, Instant from, Instant to) {
        for (Reading r : readings) {
            if (Metric.STEPS.equals(r.metric) && r.time.isAfter(from) && !r.time.isAfter(to)) return true;
        }
        return false;
    }
}
