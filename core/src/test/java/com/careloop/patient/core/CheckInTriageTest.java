package com.careloop.patient.core;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class CheckInTriageTest {
    @Test public void evaluate() {
        assertEquals(CheckInTriage.OUTCOME_ROUTINE, CheckInTriage.evaluate(0, 0, 0, 0));
        assertEquals(CheckInTriage.OUTCOME_ROUTINE, CheckInTriage.evaluate(1, 0, 0, 0));
        assertEquals(CheckInTriage.OUTCOME_CALL_TODAY, CheckInTriage.evaluate(2, 0, 0, 0));
        assertEquals(CheckInTriage.OUTCOME_CALL_TODAY, CheckInTriage.evaluate(0, 1, 0, 0));
        assertEquals(CheckInTriage.OUTCOME_CALL_TODAY, CheckInTriage.evaluate(0, 0, 1, 0));
        assertEquals(CheckInTriage.OUTCOME_CALL_TODAY, CheckInTriage.evaluate(0, 0, 0, 1));
        assertEquals(CheckInTriage.OUTCOME_EMERGENCY, CheckInTriage.evaluate(0, 2, 0, 0));
        assertEquals(CheckInTriage.OUTCOME_EMERGENCY, CheckInTriage.evaluate(2, 2, 1, 1));
    }

    @Test(expected = IllegalArgumentException.class)
    public void outOfRangeThrows() { CheckInTriage.evaluate(3, 0, 0, 0); }

    @Test public void banner() {
        assertEquals(CheckInTriage.BANNER_NONE, CheckInTriage.banner(CheckInTriage.UNSET, CheckInTriage.UNSET));
        assertEquals(CheckInTriage.BANNER_EMERGENCY, CheckInTriage.banner(2, 1));
        assertEquals(CheckInTriage.BANNER_INFECTION, CheckInTriage.banner(CheckInTriage.UNSET, 1));
    }

    // v2: map-based triage and banner

    private static java.util.Map<String, Integer> m(Object... kv) {
        java.util.Map<String, Integer> out = new java.util.LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) out.put((String) kv[i], (Integer) kv[i + 1]);
        return out;
    }

    @Test public void evaluateMap() {
        assertEquals(CheckInTriage.OUTCOME_ROUTINE, CheckInTriage.evaluate(m("tired", 0, "breath", 0, "pain", 3)));
        assertEquals(CheckInTriage.OUTCOME_CALL_TODAY, CheckInTriage.evaluate(m("pain", 8)));
        assertEquals(CheckInTriage.OUTCOME_CALL_TODAY, CheckInTriage.evaluate(m("fever", 1)));
        assertEquals(CheckInTriage.OUTCOME_CALL_TODAY, CheckInTriage.evaluate(m("dizziness", 2)));
        assertEquals(CheckInTriage.OUTCOME_EMERGENCY, CheckInTriage.evaluate(m("breath", 2, "pain", 0)));
    }

    @Test(expected = IllegalArgumentException.class)
    public void evaluateMapOutOfRange() { CheckInTriage.evaluate(m("pain", 11)); }

    @Test public void bannerMap() {
        assertEquals(CheckInTriage.BANNER_INFECTION, CheckInTriage.banner(m("fever", 1), true));
        assertEquals(CheckInTriage.BANNER_NONE, CheckInTriage.banner(m("fever", 1), false));
        assertEquals(CheckInTriage.BANNER_DIZZY, CheckInTriage.banner(m("dizziness", 2), false));
        assertEquals(CheckInTriage.BANNER_EMERGENCY, CheckInTriage.banner(m("breath", 2, "incision", 1), true));
    }
}
