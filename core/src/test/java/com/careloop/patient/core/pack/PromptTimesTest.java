package com.careloop.patient.core.pack;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** The random movement prompts: three a day, away from doses and from each other, the same on every refresh. */
public class PromptTimesTest {
    private static final LocalTime FROM = LocalTime.of(9, 0), TO = LocalTime.of(21, 0);
    private static final List<LocalTime> DOSES =
            Arrays.asList(LocalTime.of(8, 0), LocalTime.of(12, 0), LocalTime.of(16, 0), LocalTime.of(20, 0));

    @Test public void threeADayInsideTheHoursAwayFromDosesAndApart() {
        for (int d = 0; d < 60; d++) {
            LocalDate day = LocalDate.of(2026, 11, 1).plusDays(d);
            List<LocalTime> t = PromptTimes.pick(day, FROM, TO, DOSES, 42L);
            assertEquals(day.toString(), 3, t.size());
            for (int i = 0; i < t.size(); i++) {
                assertFalse(t.get(i).isBefore(FROM));
                assertFalse(t.get(i).isAfter(TO));
                for (LocalTime dose : DOSES) {
                    assertTrue(Math.abs(Duration.between(dose, t.get(i)).toMinutes()) >= 60);
                }
                if (i > 0) assertTrue(Duration.between(t.get(i - 1), t.get(i)).toMinutes() >= 120);
            }
        }
    }

    @Test public void theSameDayAndSeedGiveTheSameTimes() {
        LocalDate day = LocalDate.of(2026, 11, 20);
        assertEquals(PromptTimes.pick(day, FROM, TO, DOSES, 7L), PromptTimes.pick(day, FROM, TO, DOSES, 7L));
        assertNotEquals(PromptTimes.pick(day, FROM, TO, DOSES, 7L), PromptTimes.pick(day.plusDays(1), FROM, TO, DOSES, 7L));
    }

    @Test public void dosesThatLeaveNoRoomLeaveNoPrompts() {
        List<LocalTime> hourly = Arrays.asList(LocalTime.of(9, 0), LocalTime.of(10, 30), LocalTime.of(12, 0));
        assertEquals(Collections.emptyList(), PromptTimes.pick(LocalDate.of(2026, 11, 20),
                LocalTime.of(9, 30), LocalTime.of(11, 30), hourly, 1L));
    }

    @Test public void noHoursNoPrompts() {
        assertTrue(PromptTimes.pick(LocalDate.of(2026, 11, 20), TO, FROM, DOSES, 1L).isEmpty());
    }
}
