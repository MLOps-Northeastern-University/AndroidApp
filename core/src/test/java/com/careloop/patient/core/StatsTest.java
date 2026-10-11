package com.careloop.patient.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class StatsTest {
    private static List<Double> oneToTen() {
        List<Double> xs = new ArrayList<>();
        for (int i = 1; i <= 10; i++) xs.add((double) i);
        return xs;
    }

    @Test public void mean() {
        assertEquals(2.0, Stats.mean(Arrays.asList(1.0, 2.0, 3.0)), 1e-9);
    }

    @Test public void percentiles() {
        assertEquals(1.0, Stats.percentile(oneToTen(), 10), 1e-9);
        assertEquals(5.0, Stats.percentile(oneToTen(), 50), 1e-9);
        assertEquals(1.0, Stats.percentile(oneToTen(), 0), 1e-9);
        assertEquals(10.0, Stats.percentile(oneToTen(), 100), 1e-9);
    }

    @Test public void emptyReturnsNull() {
        assertNull(Stats.mean(Collections.<Double>emptyList()));
        assertNull(Stats.min(Collections.<Double>emptyList()));
        assertNull(Stats.percentile(Collections.<Double>emptyList(), 50));
    }

    @Test(expected = IllegalArgumentException.class)
    public void percentileOutOfRange() { Stats.percentile(oneToTen(), 101); }
}
