package com.careloop.patient.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;

public class DataQualityTest {
    static final Instant NOW = Instant.parse("2026-10-02T15:00:00Z");

    static DataQuality.Inputs healthy() {
        DataQuality.Inputs in = new DataQuality.Inputs();
        in.hcAvailable = true;
        in.stepsGranted = true;
        in.backgroundGranted = true;
        in.backgroundRestricted = false;
        in.lastAnyRecord = NOW.minus(Duration.ofHours(1));
        in.lastWatchRecord = NOW.minus(Duration.ofHours(1));
        in.now = NOW;
        return in;
    }

    @Test public void unavailable() {
        DataQuality.Inputs in = healthy();
        in.hcAvailable = false;
        in.stepsGranted = false;
        assertEquals(Collections.singletonList(DataQuality.HC_UNAVAILABLE), DataQuality.findProblems(in));
    }

    @Test public void allFine() {
        assertTrue(DataQuality.findProblems(healthy()).isEmpty());
    }

    @Test public void noRecentData() {
        DataQuality.Inputs in = healthy();
        in.lastAnyRecord = NOW.minus(Duration.ofHours(50));
        in.lastWatchRecord = null;
        in.backgroundGranted = false;
        assertEquals(Arrays.asList(DataQuality.NO_RECENT_DATA, DataQuality.BACKGROUND_BLOCKED), DataQuality.findProblems(in));
    }

    @Test public void watchSilent() {
        DataQuality.Inputs in = healthy();
        in.lastWatchRecord = NOW.minus(Duration.ofHours(30));
        in.lastAnyRecord = NOW.minus(Duration.ofHours(1));
        assertEquals(Collections.singletonList(DataQuality.WATCH_SILENT), DataQuality.findProblems(in));
    }

    @Test public void batteryRestricted() {
        DataQuality.Inputs in = healthy();
        in.backgroundRestricted = true;
        assertEquals(Collections.singletonList(DataQuality.BATTERY_RESTRICTED), DataQuality.findProblems(in));
    }
}
