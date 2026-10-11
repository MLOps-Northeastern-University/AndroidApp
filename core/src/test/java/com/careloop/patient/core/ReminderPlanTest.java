package com.careloop.patient.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class ReminderPlanTest {
    static final LocalDate D = LocalDate.of(2026, 10, 2);

    /** The 5 discharge medicines from the demo care plan, with Furosemide ending on D. */
    static List<Medication> meds() {
        return Arrays.asList(
                new Medication("Aspirin", "81 mg tablet", Collections.singletonList("Morning"), null),
                new Medication("Metoprolol tartrate", "25 mg tablet", Arrays.asList("Morning", "Evening"), null),
                new Medication("Atorvastatin", "80 mg tablet", Collections.singletonList("Bedtime"), null),
                new Medication("Furosemide", "20 mg tablet", Collections.singletonList("Morning"), D.toString()),
                new Medication("Acetaminophen", "650 mg", Collections.singletonList("Every 6 hours if needed"), null));
    }

    @Test public void dosesOnEndDate() {
        List<ReminderPlan.Dose> d = ReminderPlan.dosesFor(D, meds());
        int[][] expected = {{0, 0}, {1, 0}, {3, 0}, {1, 2}, {2, 3}};
        assertEquals(expected.length, d.size());
        for (int i = 0; i < expected.length; i++) {
            assertEquals(expected[i][0], d.get(i).medIndex);
            assertEquals(ReminderPlan.SLOTS.get(expected[i][1]), d.get(i).slot);
        }
    }

    @Test public void dosesAfterEndDate() {
        assertEquals(4, ReminderPlan.dosesFor(D.plusDays(1), meds()).size());
    }

    @Test public void slotLabels() {
        assertNull(ReminderPlan.slotFor("Every 6 hours if needed"));
        assertEquals(ReminderPlan.BEDTIME, ReminderPlan.slotFor("Bedtime"));
        assertEquals(ReminderPlan.EVENING, ReminderPlan.slotFor("At night"));
    }

    @Test public void asNeeded() {
        assertEquals(Collections.singletonList(4), ReminderPlan.asNeeded(meds()));
    }
}
