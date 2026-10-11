package com.careloop.patient.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class AdherenceRulesTest {
    static final LocalDate D = ReminderPlanTest.D;

    static Map<String, LocalTime> times() {
        Map<String, LocalTime> t = new HashMap<>();
        t.put(ReminderPlan.MORNING, LocalTime.of(8, 0));
        t.put(ReminderPlan.MIDDAY, LocalTime.of(12, 0));
        t.put(ReminderPlan.EVENING, LocalTime.of(18, 0));
        t.put(ReminderPlan.BEDTIME, LocalTime.of(21, 30));
        return t;
    }

    static void markAll(List<AdherenceRules.DoseRecord> out, LocalDate date, List<ReminderPlan.Dose> doses, String onlySlot) {
        for (ReminderPlan.Dose d : doses) {
            if (onlySlot == null || onlySlot.equals(d.slot)) {
                out.add(new AdherenceRules.DoseRecord(date, d.slot, d.medIndex, AdherenceRules.TAKEN));
            }
        }
    }

    @Test public void eveningNotPastGrace() {
        List<ReminderPlan.Dose> y = ReminderPlan.dosesFor(D.minusDays(1), ReminderPlanTest.meds());
        List<ReminderPlan.Dose> t = ReminderPlan.dosesFor(D, ReminderPlanTest.meds());
        List<AdherenceRules.DoseRecord> r = new ArrayList<>();
        markAll(r, D.minusDays(1), y, null);
        markAll(r, D, t, ReminderPlan.MORNING);
        assertEquals(0, AdherenceRules.missedCount(D, t, r, D.atTime(19, 0), times()));
        assertNull(AdherenceRules.evaluate(D.atTime(19, 0), y, t, r, times()));
    }

    @Test public void eveningMissedBedtimeNotYet() {
        List<ReminderPlan.Dose> y = ReminderPlan.dosesFor(D.minusDays(1), ReminderPlanTest.meds());
        List<ReminderPlan.Dose> t = ReminderPlan.dosesFor(D, ReminderPlanTest.meds());
        List<AdherenceRules.DoseRecord> r = new ArrayList<>();
        markAll(r, D.minusDays(1), y, null);
        markAll(r, D, t, ReminderPlan.MORNING);
        LocalDateTime now = D.atTime(23, 0);
        assertEquals(1, AdherenceRules.missedCount(D, t, r, now, times()));
        assertNull(AdherenceRules.evaluate(now, y, t, r, times()));
    }

    @Test public void yesterdayEveningAndBedtimeMissed() {
        List<ReminderPlan.Dose> y = ReminderPlan.dosesFor(D.minusDays(1), ReminderPlanTest.meds());
        List<ReminderPlan.Dose> t = ReminderPlan.dosesFor(D, ReminderPlanTest.meds());
        List<AdherenceRules.DoseRecord> r = new ArrayList<>();
        markAll(r, D.minusDays(1), y, ReminderPlan.MORNING);
        Finding f = AdherenceRules.evaluate(D.atTime(9, 0), y, t, r, times());
        assertNotNull(f);
        assertEquals(Finding.DOSES_MISSED, f.code);
        assertEquals(2.0, f.value, 1e-9);
    }

    @Test public void adherenceFraction() {
        List<ReminderPlan.Dose> t = ReminderPlan.dosesFor(D, ReminderPlanTest.meds());
        List<AdherenceRules.DoseRecord> r = new ArrayList<>();
        markAll(r, D, t, ReminderPlan.MORNING);
        assertEquals(0.6, AdherenceRules.adherence(D, t, r), 1e-9);
    }
}
