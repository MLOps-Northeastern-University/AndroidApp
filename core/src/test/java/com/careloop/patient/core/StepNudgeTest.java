package com.careloop.patient.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.time.LocalTime;

public class StepNudgeTest {
    @Test public void shortAndMinutes() {
        assertEquals(520, StepNudge.stepsShort(2480, 3000));
        assertEquals(6, StepNudge.walkMinutes(520));
        assertEquals(2, StepNudge.walkMinutes(10));
        assertEquals(30, StepNudge.walkMinutes(5000));
        assertEquals(0, StepNudge.walkMinutes(0));
    }

    @Test public void shouldNotify() {
        assertTrue(StepNudge.shouldNotify(2480, 3000, LocalTime.of(17, 30), false));
        assertFalse(StepNudge.shouldNotify(2480, 3000, LocalTime.of(14, 59), false));
        assertFalse(StepNudge.shouldNotify(2480, 3000, LocalTime.of(20, 30), false));
        assertFalse(StepNudge.shouldNotify(2480, 3000, LocalTime.of(17, 30), true));
        assertFalse(StepNudge.shouldNotify(3000, 3000, LocalTime.of(17, 30), false));
    }
}
