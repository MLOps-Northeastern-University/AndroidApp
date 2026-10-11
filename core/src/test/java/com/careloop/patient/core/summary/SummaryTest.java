package com.careloop.patient.core.summary;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.careloop.patient.core.reading.Reading;
import com.careloop.patient.core.reading.SleepStages;

import org.junit.Test;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class SummaryTest {
    private static final ZoneId ZONE = ZoneId.of("America/New_York");
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 14);
    private static final Instant NOW = TODAY.atTime(15, 0).atZone(ZONE).toInstant();

    /** A night that ends on {@code day} at 06:30 local, with the given minutes of deep, light, REM, and awake. */
    private static Reading night(LocalDate day, int deep, int light, int rem, int awake, int wakes) {
        Instant end = day.atTime(6, 30).atZone(ZONE).toInstant();
        Instant start = end.minus(Duration.ofMinutes(deep + light + rem + awake));
        List<SleepStages.Segment> segs = new ArrayList<>();
        long t = start.getEpochSecond();
        int[][] plan = {{light, SleepStages.LIGHT}, {deep, SleepStages.DEEP}, {rem, SleepStages.REM}};
        int awakeEach = wakes == 0 ? 0 : awake / wakes;
        for (int[] p : plan) {
            segs.add(new SleepStages.Segment(t, t + p[0] * 60L, p[1]));
            t += p[0] * 60L;
        }
        for (int w = 0; w < wakes; w++) {
            // Wake-ups between asleep segments: put them inside the light block by splitting it.
            segs.add(new SleepStages.Segment(start.getEpochSecond() + 60L * (10 + w * 20), start.getEpochSecond() + 60L * (10 + w * 20) + awakeEach * 60L,
                    SleepStages.AWAKE));
        }
        return Reading.sleepSession("s" + day, start, end, SleepStages.compute(start.getEpochSecond(), end.getEpochSecond(), segs), null);
    }

    private static Reading hr(Instant start, double avg, long max) {
        return Reading.heartRateBucket("h" + start, start, start.plus(Duration.ofMinutes(15)), avg, (long) avg - 3, max, 45, null);
    }

    private static Reading steps(Instant start, long n) {
        return Reading.stepsBucket("st" + start, start, start.plus(Duration.ofMinutes(15)), n, null);
    }

    @Test public void lastNightComparesWithTheUsual() {
        List<Reading> r = new ArrayList<>();
        for (int d = 1; d <= 5; d++) r.add(night(TODAY.minusDays(d), 90, 240, 100, 20, 2));   // 7 h 10 min asleep
        r.add(night(TODAY, 40, 170, 60, 30, 3));                                             // 4 h 30 min
        SleepSummary s = SleepSummary.latest(r, NOW);
        assertNotNull(s);
        assertEquals(270, s.asleepMin);
        assertEquals(40, s.deepMin);
        assertEquals(Integer.valueOf(3), s.wakeCount);
        assertEquals(430.0, s.usualAsleepMin, 0.01);
        assertEquals(Compare.LESS, s.asleepCompared());
        assertEquals(Compare.LESS, s.deepCompared());
    }

    @Test public void noUsualWithFewerThanThreeNights() {
        List<Reading> r = Arrays.asList(night(TODAY.minusDays(1), 90, 240, 100, 20, 2), night(TODAY, 85, 250, 95, 10, 1));
        SleepSummary s = SleepSummary.latest(r, NOW);
        assertNull(s.usualAsleepMin);
        assertEquals(Compare.UNKNOWN, s.asleepCompared());
    }

    @Test public void sessionsOlderThanTwoDaysAreNotShown() {
        List<Reading> r = Arrays.asList(night(TODAY.minusDays(3), 90, 240, 100, 20, 2));
        assertNull(SleepSummary.latest(r, NOW));
    }

    @Test public void beforeWakingUpTheNightBeforeIsShown() {
        Instant twoAm = TODAY.atTime(2, 0).atZone(ZONE).toInstant();
        List<Reading> r = Arrays.asList(night(TODAY.minusDays(2), 90, 240, 100, 20, 2), night(TODAY.minusDays(1), 80, 230, 90, 15, 1));
        SleepSummary s = SleepSummary.latest(r, twoAm);
        assertNotNull(s);
        assertEquals(400, s.asleepMin);
        assertTrue(!s.endedOn(TODAY, ZONE) && s.endedOn(TODAY.minusDays(1), ZONE));
    }

    @Test public void heartRateTodayLeavesOutSleep() {
        List<Reading> r = new ArrayList<>();
        Reading n = night(TODAY, 90, 240, 100, 20, 2);
        r.add(n);
        r.add(hr(n.start().plus(Duration.ofMinutes(60)), 55, 60));                   // asleep
        r.add(hr(TODAY.atTime(9, 0).atZone(ZONE).toInstant(), 72, 90));
        r.add(hr(TODAY.atTime(12, 0).atZone(ZONE).toInstant(), 98, 121));
        r.add(hr(TODAY.atTime(14, 0).atZone(ZONE).toInstant(), 66, 70));
        DaySummary d = DaySummary.of(r, NOW, ZONE);
        assertEquals(Integer.valueOf(66), d.hrLow);
        assertEquals(Integer.valueOf(121), d.hrHigh);
        assertEquals(Integer.valueOf(79), d.hrAverage);
        assertEquals(Integer.valueOf(55), d.hrAsleep);
        assertNull(d.usualHrAsleep);
    }

    @Test public void aNightInProgressIsNotTheDay() {
        Instant twoAm = TODAY.atTime(2, 0).atZone(ZONE).toInstant();
        List<Reading> r = Arrays.asList(hr(TODAY.atTime(1, 0).atZone(ZONE).toInstant(), 54, 58));
        DaySummary d = DaySummary.of(r, twoAm, ZONE);
        assertNull(d.hrAverage);
    }

    @Test public void asleepHeartRateUsualFromEarlierNights() {
        List<Reading> r = new ArrayList<>();
        for (int day = 0; day <= 4; day++) {
            Reading n = night(TODAY.minusDays(day), 90, 240, 100, 20, 2);
            r.add(n);
            r.add(hr(n.start().plus(Duration.ofMinutes(90)), day == 0 ? 63 : 56, 60));
        }
        DaySummary d = DaySummary.of(r, NOW, ZONE);
        assertEquals(Integer.valueOf(63), d.hrAsleep);
        assertEquals(56.0, d.usualHrAsleep, 0.01);
        assertEquals(Compare.MORE, d.asleepHrCompared());
    }

    @Test public void stepsSoFarAgainstTheSameTimeOnEarlierDays() {
        List<Reading> r = new ArrayList<>();
        for (int day = 0; day <= 4; day++) {
            LocalDate date = TODAY.minusDays(day);
            r.add(steps(date.atTime(8, 0).atZone(ZONE).toInstant(), day == 0 ? 1000 : 3000));
            r.add(steps(date.atTime(18, 0).atZone(ZONE).toInstant(), 5000));   // after 15:00: not counted
        }
        DaySummary d = DaySummary.of(r, NOW, ZONE);
        assertEquals(1000, d.steps);
        assertEquals(3000.0, d.usualStepsByNow, 0.01);
        assertEquals(Compare.LESS, d.stepsCompared());
    }

    @Test public void noStepComparisonEarlyInTheDay() {
        List<Reading> r = new ArrayList<>();
        Instant threeAm = TODAY.atTime(3, 0).atZone(ZONE).toInstant();
        for (int day = 0; day <= 4; day++) {
            LocalDate date = TODAY.minusDays(day);
            r.add(steps(date.atTime(day == 0 ? 1 : 9, 0).atZone(ZONE).toInstant(), 900));   // usual days start at 9
        }
        DaySummary d = DaySummary.of(r, threeAm, ZONE);
        assertEquals(900, d.steps);
        assertEquals(Compare.UNKNOWN, d.stepsCompared());
    }

    @Test public void compareTolerances() {
        assertEquals(Compare.SAME, Compare.of(410, 430.0, SleepSummary.SAME_ASLEEP_MIN));
        assertEquals(Compare.MORE, Compare.of(480, 430.0, SleepSummary.SAME_ASLEEP_MIN));
        assertEquals(Compare.UNKNOWN, Compare.of(480, null, SleepSummary.SAME_ASLEEP_MIN));
        assertEquals(2.5, Compare.usual(Arrays.asList(1, 2, 3, 4)), 0.001);
        assertTrue(Compare.usual(Arrays.asList(1, 2)) == null);
    }

    /** A nap is not "last night", does not restart the day, and its heart rate is not counted as awake. */
    @Test public void aNapIsNotTheNight() {
        List<Reading> r = new ArrayList<>();
        for (int d = 1; d <= 4; d++) r.add(night(TODAY.minusDays(d), 90, 240, 100, 20, 2));
        r.add(night(TODAY, 85, 250, 95, 10, 1));   // ends 06:30, 7 h 10 min asleep
        Instant napStart = TODAY.atTime(13, 0).atZone(ZONE).toInstant();
        Instant napEnd = napStart.plus(Duration.ofMinutes(60));
        r.add(Reading.sleepSession("nap", napStart, napEnd, SleepStages.compute(napStart.getEpochSecond(),
                napEnd.getEpochSecond(), java.util.Collections.singletonList(new SleepStages.Segment(
                        napStart.getEpochSecond(), napEnd.getEpochSecond(), SleepStages.LIGHT))), null));
        r.add(hr(TODAY.atTime(9, 0).atZone(ZONE).toInstant(), 80, 95));    // awake, before the nap
        r.add(hr(TODAY.atTime(13, 15).atZone(ZONE).toInstant(), 58, 61));  // during the nap
        r.add(hr(TODAY.atTime(14, 30).atZone(ZONE).toInstant(), 84, 99));  // awake, after it

        SleepSummary s = SleepSummary.latest(r, NOW);
        assertEquals(430, s.asleepMin);   // the night, not the 60-minute nap
        assertTrue(s.endedOn(TODAY, ZONE));
        DaySummary d = DaySummary.of(r, NOW, ZONE);
        assertEquals(Integer.valueOf(80), d.hrLow);    // 09:00 still counts: the nap did not start the day
        assertEquals(Integer.valueOf(82), d.hrAverage);
    }

    /** On the day the clocks go back, steps by 10:00 are compared with earlier days up to 10:00, not 11:00. */
    @Test public void usualStepsUseTheSameClockTimeOnADaylightSavingDay() {
        LocalDate fallBack = LocalDate.of(2026, 11, 1);
        Instant now = fallBack.atTime(10, 0).atZone(ZONE).toInstant();
        List<Reading> r = new ArrayList<>();
        for (int d = 1; d <= 3; d++) {
            LocalDate day = fallBack.minusDays(d);
            r.add(steps(day.atTime(8, 0).atZone(ZONE).toInstant(), 500));
            r.add(steps(day.atTime(10, 30).atZone(ZONE).toInstant(), 1000));   // after 10:00: not "by now"
        }
        r.add(steps(fallBack.atTime(8, 0).atZone(ZONE).toInstant(), 520));
        DaySummary d = DaySummary.of(r, now, ZONE);
        assertEquals(500.0, d.usualStepsByNow, 0.01);
        assertEquals(Compare.SAME, d.stepsCompared());
    }
}
