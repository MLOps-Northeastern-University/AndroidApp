package com.careloop.patient.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;

import org.json.JSONObject;
import org.junit.Test;

import java.time.LocalDate;
import java.util.Arrays;

public class SummaryJsonTest {
    @Test public void ayushRoundTrip() throws Exception {
        DailySummary a = AnomalyRulesTest.ayushBuilder(6)
                .distanceMeters(1488.0).restingHrEstimated(true).addSource("com.example.watch").build();
        DailySummary b = SummaryJson.fromJson(new JSONObject(SummaryJson.toJson(a).toString()));
        assertEquals(a.date, b.date);
        assertEquals(a.steps, b.steps);
        assertEquals(a.distanceMeters, b.distanceMeters);
        assertEquals(a.restingHr, b.restingHr);
        assertEquals(a.restingHrEstimated, b.restingHrEstimated);
        assertEquals(a.spo2AvgPct, b.spo2AvgPct);
        assertEquals(a.spo2MinPct, b.spo2MinPct);
        assertEquals(a.respRateAvg, b.respRateAvg);
        assertEquals(a.sleepMinutes, b.sleepMinutes);
        assertEquals(a.wakeCount, b.wakeCount);
        assertEquals(a.vo2Max, b.vo2Max);
        assertEquals(a.sources, b.sources);
    }

    @Test public void onlyDateAndSteps() throws Exception {
        DailySummary a = new DailySummary.Builder(LocalDate.of(2026, 10, 2)).steps(1200L).build();
        JSONObject o = SummaryJson.toJson(a);
        assertFalse(o.has("restingHr"));
        assertFalse(o.has("spo2Avg"));
        assertFalse(o.has("spo2Min"));
        assertFalse(o.has("respRateAvg"));
        assertFalse(o.has("sleepMinutes"));
        assertFalse(o.has("wakeCount"));
        assertFalse(o.has("vo2Max"));
        assertFalse(o.has("distanceMeters"));
        DailySummary b = SummaryJson.fromJson(o);
        assertEquals(Long.valueOf(1200L), b.steps);
        assertNull(b.restingHr);
        assertNull(b.spo2AvgPct);
        assertNull(b.respRateAvg);
        assertNull(b.sleepMinutes);
        assertNull(b.wakeCount);
        assertNull(b.vo2Max);
        assertNull(b.distanceMeters);
    }

    @Test public void sourcesSorted() throws Exception {
        DailySummary a = new DailySummary.Builder(LocalDate.of(2026, 10, 2))
                .addSource("z.pkg").addSource("a.pkg").addSource("m.pkg").build();
        JSONObject o = SummaryJson.toJson(a);
        assertEquals("a.pkg", o.getJSONArray("sources").getString(0));
        assertEquals(Arrays.asList("a.pkg", "m.pkg", "z.pkg"), SummaryJson.fromJson(o).sources);
    }
}
