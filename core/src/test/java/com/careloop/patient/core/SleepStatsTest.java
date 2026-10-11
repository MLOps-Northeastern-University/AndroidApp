package com.careloop.patient.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

public class SleepStatsTest {
    @Test public void noSegments() {
        SleepStats s = SleepStats.compute(0L, 7L * 3600L, new ArrayList<SleepStats.Segment>());
        assertEquals(420, s.asleepMinutes);
        assertNull(s.wakeCount);
    }

    @Test public void stagedSession() {
        List<SleepStats.Segment> g = new ArrayList<>();
        long t = 0L;
        g.add(new SleepStats.Segment(t, t + 3600, SleepStats.STAGE_ASLEEP)); t += 3600;
        g.add(new SleepStats.Segment(t, t + 300, SleepStats.STAGE_AWAKE)); t += 300;
        g.add(new SleepStats.Segment(t, t + 3600, SleepStats.STAGE_ASLEEP)); t += 3600;
        g.add(new SleepStats.Segment(t, t + 30, SleepStats.STAGE_AWAKE)); t += 30;
        g.add(new SleepStats.Segment(t, t + 1800, SleepStats.STAGE_ASLEEP)); t += 1800;
        g.add(new SleepStats.Segment(t, t + 600, SleepStats.STAGE_AWAKE)); t += 600;
        SleepStats s = SleepStats.compute(0L, t, g);
        assertEquals(150, s.asleepMinutes);
        assertEquals(Integer.valueOf(1), s.wakeCount);
    }
}
