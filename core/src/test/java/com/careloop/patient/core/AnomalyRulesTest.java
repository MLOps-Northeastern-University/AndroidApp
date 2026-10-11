package com.careloop.patient.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class AnomalyRulesTest {
    static final LocalDate START = LocalDate.of(2026, 9, 26);
    static final LocalDate TODAY = LocalDate.of(2026, 10, 2);
    static final Baseline BASE = new Baseline(66, 5, 15.0, 2.0, 96.0, 3000);

    static final long[] STEPS = {900, 1800, 2700, 3150, 2900, 2600, 2480};
    static final int[] RHR = {68, 67, 69, 68, 72, 76, 79};
    static final double[] RR = {15, 16, 15, 16, 18, 20, 21};
    static final double[] SPO2_AVG = {96, 96, 95, 96, 95, 94, 94};
    static final double[] SPO2_MIN = {94, 95, 93, 94, 93, 93, 93};
    static final int[] SLEEP = {396, 432, 408, 420, 384, 366, 348};
    static final int[] WAKE = {2, 2, 3, 2, 4, 5, 6};
    static final Double[] VO2 = {24.0, null, null, null, 22.1, null, 20.4};

    static DailySummary.Builder ayushBuilder(int i) {
        return new DailySummary.Builder(START.plusDays(i))
                .steps(STEPS[i])
                .restingHr(RHR[i])
                .respRateAvg(RR[i])
                .spo2AvgPct(SPO2_AVG[i])
                .spo2MinPct(SPO2_MIN[i])
                .sleepMinutes(SLEEP[i])
                .wakeCount(WAKE[i])
                .vo2Max(VO2[i]);
    }

    /** The shared "Ayush" fixture: 2026-09-26 to 2026-10-02. */
    static List<DailySummary> ayush() {
        List<DailySummary> out = new ArrayList<>();
        for (int i = 0; i < 7; i++) out.add(ayushBuilder(i).build());
        return out;
    }

    private static List<String> codes(List<Finding> fs) {
        List<String> out = new ArrayList<>();
        for (Finding f : fs) out.add(f.code);
        return out;
    }

    private static Finding find(List<Finding> fs, String code) {
        for (Finding f : fs) if (f.code.equals(code)) return f;
        return null;
    }

    @Test public void ayushToday() {
        List<Finding> fs = AnomalyRules.evaluate(ayush(), BASE, TODAY);
        assertEquals(Arrays.asList(Finding.RHR_UP_STEPS_DOWN, Finding.RHR_ABOVE_BASELINE,
                Finding.RR_ABOVE_BASELINE, Finding.SLEEP_FRAGMENTED), codes(fs));
        assertEquals(7.0, fs.get(0).value, 1e-9);
    }

    @Test public void noStrictRiseNoTrend() {
        List<DailySummary> days = ayush();
        days.set(5, ayushBuilder(5).restingHr(72).build());
        List<Finding> fs = AnomalyRules.evaluate(days, BASE, TODAY);
        assertFalse(codes(fs).contains(Finding.RHR_UP_STEPS_DOWN));
    }

    @Test public void lowOxygenSeverity() {
        List<DailySummary> days = ayush();
        days.set(6, ayushBuilder(6).spo2MinPct(89.0).build());
        Finding f = find(AnomalyRules.evaluate(days, BASE, TODAY), Finding.SPO2_LOW_NIGHT);
        assertNotNull(f);
        assertEquals(Finding.ALERT, f.severity);

        days.set(6, ayushBuilder(6).spo2MinPct(91.0).build());
        f = find(AnomalyRules.evaluate(days, BASE, TODAY), Finding.SPO2_LOW_NIGHT);
        assertNotNull(f);
        assertEquals(Finding.WATCH, f.severity);
    }

    @Test public void stepGoalMissedThreeDays() {
        List<DailySummary> days = ayush();
        days.set(3, ayushBuilder(3).steps(2000L).build());
        days.set(4, ayushBuilder(4).steps(2100L).build());
        days.set(5, ayushBuilder(5).steps(2200L).build());
        assertTrue(codes(AnomalyRules.evaluate(days, BASE, TODAY)).contains(Finding.STEP_GOAL_MISSED_3D));
    }

    @Test public void emptyList() {
        List<Finding> fs = AnomalyRules.evaluate(Collections.<DailySummary>emptyList(), BASE, TODAY);
        assertTrue(fs.isEmpty());
    }

    // v2: weight and blood pressure rules (7 to 9)

    private static DailySummary weightDay(LocalDate d, double kg) {
        return new DailySummary.Builder(d).weightKg(kg).build();
    }

    @Test public void weightGainOneDay() {
        Baseline b = new Baseline(66, 5, 15.0, 2.0, 96.0, 3000);
        List<DailySummary> days = Arrays.asList(
                weightDay(TODAY.minusDays(7), 80.0), weightDay(TODAY.minusDays(1), 81.0), weightDay(TODAY, 82.0));
        Finding f = find(AnomalyRules.evaluate(days, b, TODAY), Finding.WEIGHT_GAIN);
        assertNotNull(f);
        assertEquals(1.0, f.value, 1e-9);
        assertEquals("Weight up 1.0 kg in 1 day", f.detail);
    }

    @Test public void weightGainOneWeek() {
        Baseline b = new Baseline(66, 5, 15.0, 2.0, 96.0, 3000);
        List<DailySummary> days = Arrays.asList(
                weightDay(TODAY.minusDays(7), 80.0), weightDay(TODAY.minusDays(1), 81.6), weightDay(TODAY, 82.4));
        Finding f = find(AnomalyRules.evaluate(days, b, TODAY), Finding.WEIGHT_GAIN);
        assertNotNull(f);
        assertEquals(2.4, f.value, 1e-6);
        assertEquals("Weight up 2.4 kg in 7 days", f.detail);
    }

    @Test public void bloodPressureHighAndLow() {
        Baseline b = new Baseline(66, 5, 15.0, 2.0, 96.0, 3000);
        DailySummary t = new DailySummary.Builder(TODAY).bpSystolicMax(186).bpDiastolicMax(100).bpSystolicMin(86).build();
        List<Finding> fs = AnomalyRules.evaluate(Collections.singletonList(t), b, TODAY);
        assertEquals(Arrays.asList(Finding.BP_VERY_HIGH, Finding.BP_LOW), codes(fs));
        assertEquals(Finding.ALERT, fs.get(0).severity);
        assertEquals(Finding.WATCH, fs.get(1).severity);
    }
}
