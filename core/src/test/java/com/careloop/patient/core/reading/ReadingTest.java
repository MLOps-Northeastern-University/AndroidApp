package com.careloop.patient.core.reading;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.careloop.patient.core.contract.Fixtures;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class ReadingTest {
    private static Instant t(String s) { return Instant.parse(s); }

    /** A night that adds up to the contract example: 62 deep, 210 light, 80 REM, 25 awake, 4 wake-ups. */
    static SleepStages contractNight() {
        int[][] blocks = { {SleepStages.LIGHT, 210}, {SleepStages.DEEP, 62}, {SleepStages.REM, 20}, {SleepStages.AWAKE, 6},
                {SleepStages.REM, 20}, {SleepStages.AWAKE, 6}, {SleepStages.REM, 20}, {SleepStages.AWAKE, 6},
                {SleepStages.REM, 10}, {SleepStages.AWAKE, 7}, {SleepStages.REM, 10} };
        List<SleepStages.Segment> seg = new ArrayList<>();
        long s = t("2026-11-14T03:40:00Z").getEpochSecond();
        for (int[] b : blocks) {
            seg.add(new SleepStages.Segment(s, s + b[1] * 60L, b[0]));
            s += b[1] * 60L;
        }
        return SleepStages.compute(t("2026-11-14T03:40:00Z").getEpochSecond(), t("2026-11-14T11:05:00Z").getEpochSecond(), seg);
    }

    @Test public void sleepStagesAndWakeUps() {
        SleepStages n = contractNight();
        assertEquals(62, n.deepMin);
        assertEquals(210, n.lightMin);
        assertEquals(80, n.remMin);
        assertEquals(25, n.awakeMin);
        assertEquals(Integer.valueOf(4), n.wakeCount);
    }

    @Test public void readingsBodyMatchesContract() throws Exception {
        JSONArray items = new JSONArray()
                .put(Reading.point("1f0c...uuid", Metric.BLOOD_GLUCOSE, t("2026-11-14T13:05:00Z"), 182, "after_meal",
                        "com.example.cgm", Reading.ENTRY_DEVICE).toJson())
                .put(Reading.heartRateBucket("77ab...uuid", t("2026-11-14T13:00:00Z"), t("2026-11-14T13:15:00Z"), 78, 70,
                        96, 180, "com.google.android.apps.fitness").toJson())
                .put(Reading.stepsBucket("9d2e...uuid", t("2026-11-14T13:00:00Z"), t("2026-11-14T13:15:00Z"), 420, null).toJson())
                .put(Reading.sleepSession("c4a1...uuid", t("2026-11-14T03:40:00Z"), t("2026-11-14T11:05:00Z"),
                        contractNight(), null).toJson())
                .put(Reading.bloodPressure("e81b...uuid", t("2026-11-14T12:30:00Z"), 138, 88, null, Reading.ENTRY_MANUAL).toJson());
        Fixtures.assertSameJson(Fixtures.load("readings_request.json"), new JSONObject().put("readings", items));
    }

    @Test public void sleepWithoutStages() {
        SleepStages s = SleepStages.compute(0, 7 * 3600, null);
        assertEquals(420, s.lightMin);
        assertNull(s.wakeCount);
        assertEquals(420, s.asleepMin());
    }

    @Test public void heartRateBuckets() {
        List<Buckets.HrSample> samples = new ArrayList<>();
        for (int i = 0; i < 180; i++) {
            samples.add(new Buckets.HrSample(t("2026-11-14T13:00:00Z").plusSeconds(i * 5L), 70 + (i % 27),
                    i < 100 ? "com.google.android.apps.fitness" : "com.fitbit.FitbitMobile"));
        }
        samples.add(new Buckets.HrSample(t("2026-11-14T13:16:00Z"), 99, "x"));   // next bucket, not finished yet
        List<Reading> b = Buckets.heartRate(samples, t("2026-11-14T13:20:00Z"));
        assertEquals(1, b.size());
        JSONObject o = b.get(0).toJson();
        assertEquals("2026-11-14T13:00:00Z", o.getString("start"));
        assertEquals("2026-11-14T13:15:00Z", o.getString("end"));
        assertEquals(180, o.getInt("count"));
        assertEquals(70, o.getInt("min"));
        assertEquals(96, o.getInt("max"));
        assertEquals("com.google.android.apps.fitness", o.getString("source"));
        assertEquals(b.get(0).clientId, Buckets.heartRate(samples, t("2026-11-14T14:00:00Z")).get(0).clientId);
    }

    @Test public void stepsBucketsSkipEmptyAndUnfinished() {
        Instant s = t("2026-11-14T13:00:00Z");
        assertNull(Buckets.steps(s, s.plus(Buckets.SIZE), 0, null, t("2026-11-14T14:00:00Z")));
        assertNull(Buckets.steps(s, s.plus(Buckets.SIZE), 300, null, t("2026-11-14T13:10:00Z")));
        Reading r = Buckets.steps(s, s.plus(Buckets.SIZE), 300, null, t("2026-11-14T13:15:00Z"));
        assertEquals(300.0, r.value(), 0.0);
        assertEquals(Buckets.start(t("2026-11-14T13:14:59Z")), s);
    }

    @Test public void clientIdsAreStableForDeviceData() {
        assertEquals(ClientIds.forDevice("blood_glucose", "rec-1"), ClientIds.forDevice("blood_glucose", "rec-1"));
        assertNotEquals(ClientIds.forDevice("blood_glucose", "rec-1"), ClientIds.forDevice("weight", "rec-1"));
        assertNotEquals(ClientIds.random(), ClientIds.random());
    }

    @Test public void factsForSafetyRules() {
        Reading g = Reading.point("a", Metric.BLOOD_GLUCOSE, t("2026-11-14T13:05:00Z"), 318, null, null, Reading.ENTRY_MANUAL);
        assertEquals(318.0, (Double) g.facts().get("glucose_mg_dl"), 0.0);
        Reading bp = Reading.bloodPressure("b", t("2026-11-14T12:30:00Z"), 186, 100, null, Reading.ENTRY_MANUAL);
        assertEquals(186.0, (Double) bp.facts().get("systolic_mmhg"), 0.0);
        assertEquals(100.0, (Double) bp.facts().get("diastolic_mmhg"), 0.0);
        assertEquals(Reading.fromJson(g.toJson()).clientId, "a");
    }

    @Test public void unitsAndRanges() {
        assertEquals(180, Units.mmolPerLToMgDl(10.0));
        assertEquals(82.0, Units.round1(Units.lbToKg(180.8)), 0.0);
        assertTrue(ManualRanges.glucoseOk(182));
        assertFalse(ManualRanges.glucoseOk(900));
        assertEquals("sleep_session", Metric.normalize("sleep"));
        assertFalse(Metric.isKnown("vo2_max"));
    }

    @Test(expected = IllegalArgumentException.class)
    public void unknownMetricIsRefused() {
        Reading.point("a", "vo2_max", Instant.now(), 30, null, null, null);
    }
}
