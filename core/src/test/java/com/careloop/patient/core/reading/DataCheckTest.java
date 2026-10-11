package com.careloop.patient.core.reading;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class DataCheckTest {
    private static final Instant NOW = Instant.parse("2026-11-14T20:00:00Z");

    private static DataCheck.Inputs inputs() {
        DataCheck.Inputs in = new DataCheck.Inputs();
        in.packMetrics = Arrays.asList("blood_glucose", "steps", "sleep", "heart_rate");
        in.granted = Arrays.asList("blood_glucose", "steps", "sleep_session", "heart_rate");
        in.lastWearableReading = NOW.minus(Duration.ofHours(2));
        in.now = NOW;
        return in;
    }

    @Test public void allGood() {
        assertTrue(DataCheck.find(inputs()).isEmpty());
    }

    @Test public void eachMissingPermissionIsNamed() {
        DataCheck.Inputs in = inputs();
        in.granted = Arrays.asList("steps", "heart_rate");
        List<DataCheck.Problem> p = DataCheck.find(in);
        assertEquals("[PERMISSION_OFF:blood_glucose, PERMISSION_OFF:sleep_session]", p.toString());
    }

    @Test public void silentWatchOnlyWhenAWearableMetricIsGranted() {
        DataCheck.Inputs in = inputs();
        in.lastWearableReading = NOW.minus(Duration.ofHours(25));
        assertEquals("[WATCH_SILENT]", DataCheck.find(in).toString());
        in.packMetrics = Collections.singletonList("blood_glucose");
        in.granted = Collections.singletonList("blood_glucose");
        assertTrue(DataCheck.find(in).isEmpty());
    }

    @Test public void backgroundAndBattery() {
        DataCheck.Inputs in = inputs();
        in.backgroundGranted = false;
        in.backgroundRestricted = true;
        assertEquals("[BACKGROUND_OFF, BATTERY_RESTRICTED]", DataCheck.find(in).toString());
    }

    @Test public void noHealthConnect() {
        DataCheck.Inputs in = inputs();
        in.hcAvailable = false;
        assertEquals("[HC_UNAVAILABLE]", DataCheck.find(in).toString());
    }
}
