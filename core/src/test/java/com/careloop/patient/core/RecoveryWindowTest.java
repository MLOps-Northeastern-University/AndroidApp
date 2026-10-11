package com.careloop.patient.core;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.time.LocalDate;

public class RecoveryWindowTest {
    private final RecoveryWindow w = new RecoveryWindow(LocalDate.of(2026, 9, 26), 45);

    @Test public void endAndShredDates() {
        assertEquals(LocalDate.of(2026, 11, 9), w.endDate());
        assertEquals(LocalDate.of(2026, 11, 10), w.shredDate());
    }

    @Test public void dayNumberAndDaysLeft() {
        assertEquals(7, w.dayNumber(LocalDate.of(2026, 10, 2)));
        assertEquals(38, w.daysLeft(LocalDate.of(2026, 10, 2)));
    }

    @Test public void states() {
        assertEquals(RecoveryWindow.STATE_NOT_STARTED, w.state(LocalDate.of(2026, 9, 25)));
        assertEquals(RecoveryWindow.STATE_ACTIVE, w.state(LocalDate.of(2026, 11, 9)));
        assertEquals(RecoveryWindow.STATE_EXPIRED, w.state(LocalDate.of(2026, 11, 10)));
    }

    @Test(expected = IllegalArgumentException.class)
    public void zeroLengthThrows() { new RecoveryWindow(LocalDate.of(2026, 9, 26), 0); }

    @Test(expected = IllegalArgumentException.class)
    public void nullDateThrows() { new RecoveryWindow(null, 45); }
}
