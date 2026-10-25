package com.careloop.patient.core.model;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.careloop.patient.core.contract.Fixtures;
import com.careloop.patient.core.reading.Buckets;
import com.careloop.patient.core.reading.ClientIds;
import com.careloop.patient.core.reading.Metric;
import com.careloop.patient.core.reading.Reading;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class ModelTest {
    static ModelAssignment contractModel() {
        return ModelAssignment.parseList(Fixtures.load("models_response.json")).get(0);
    }

    @Test public void assignmentMatchesContract() {
        ModelAssignment m = contractModel();
        assertEquals("diabetes_t2", m.packId);
        assertEquals("diabetes-spike-v5", m.modelId);
        assertEquals(5, m.version);
        assertEquals("/v1/me/models/diabetes-spike-v5/file", m.file);
        assertEquals(412880, m.sizeBytes);
        assertEquals(2, m.featureSpecVersion);
        assertEquals("spike_risk_2h", m.outputName);
        assertEquals(0.6, m.nudgeAbove, 1e-9);
        assertEquals(Features.SPEC_2, m.inputs);
        assertEquals(2, m.testCases.size());
        assertArrayEquals(new float[] {182f, 1.8f, 120f, 82f, 45f}, m.testCases.get(0).inputs, 0f);
        assertEquals(0.01, m.testCases.get(0).tolerance, 1e-9);
    }

    @Test public void decisions() {
        ModelAssignment m = contractModel();
        String app = "1.0.0";
        assertEquals(ModelDecision.KEEP, ModelDecision.decide(m, "diabetes-spike-v5", null, null, Features.SUPPORTED_SPECS, app));
        assertEquals(ModelDecision.DOWNLOAD, ModelDecision.decide(m, "diabetes-spike-v4", null, null, Features.SUPPORTED_SPECS, app));
        assertEquals(ModelDecision.SWITCH_BACK,
                ModelDecision.decide(m, "diabetes-spike-v6", "diabetes-spike-v5", null, Features.SUPPORTED_SPECS, app));
        assertEquals(ModelDecision.SKIP, ModelDecision.decide(m, "diabetes-spike-v4", null,
                Collections.singletonList("diabetes-spike-v5"), Features.SUPPORTED_SPECS, app));
        assertEquals(ModelDecision.UNSUPPORTED, ModelDecision.decide(m, null, null, null,
                Collections.singleton(3), app));
        assertEquals(ModelDecision.UNSUPPORTED, ModelDecision.decide(m, null, null, null, Features.SUPPORTED_SPECS, "0.9.0"));
    }

    @Test public void unknownInputNeedsAnAppRelease() throws Exception {
        JSONObject o = Fixtures.load("models_response.json").getJSONArray("models").getJSONObject(0);
        o.put("inputs", new JSONArray(Arrays.asList("glucose_last", "carbs_eaten_g")));
        ModelAssignment m = ModelAssignment.parse(o);
        assertEquals(ModelDecision.UNSUPPORTED, ModelDecision.decide(m, null, null, null, Features.SUPPORTED_SPECS, "1.0.0"));
    }

    @Test public void appVersions() {
        assertTrue(AppVersion.atLeast("1.0.0", "1.0.0"));
        assertTrue(AppVersion.atLeast("1.10.0", "1.9.3"));
        assertFalse(AppVersion.atLeast("1.0.0", "1.0.1"));
        assertTrue(AppVersion.atLeast("1.2", "1.2.0"));
        assertTrue(AppVersion.atLeast("1.0.0-debug", "1.0.0"));
        assertTrue(AppVersion.atLeast("1.0.0", null));
    }

    @Test public void testCasesWithTolerance() {
        ModelAssignment m = contractModel();
        ModelChecks.Runner good = in -> new float[] {in[0] > 150 ? 0.705f : 0.085f};
        ModelChecks.Runner off = in -> new float[] {0.5f};
        ModelChecks.Runner broken = in -> { throw new IllegalStateException("bad tensor"); };
        assertEquals(-1, ModelChecks.firstFailingTestCase(good, m.testCases));
        assertEquals(0, ModelChecks.firstFailingTestCase(off, m.testCases));
        assertEquals(0, ModelChecks.firstFailingTestCase(broken, m.testCases));
    }

    @Test public void sha256() throws Exception {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
                ModelChecks.sha256Hex(new ByteArrayInputStream("abc".getBytes(StandardCharsets.US_ASCII))));
    }

    @Test public void statusBodyMatchesContract() throws Exception {
        Fixtures.assertSameJson(Fixtures.load("models_status_request.json"), ModelBodies.status("diabetes-spike-v5",
                ModelBodies.ACTIVE, null, "diabetes-spike-v4", "1.0.0", Instant.parse("2026-11-20T14:02:00Z")));
    }

    @Test public void predictionBodyMatchesContract() throws Exception {
        JSONObject p = ModelBodies.prediction("31c7...uuid", "diabetes-spike-v5", "diabetes_t2",
                Instant.parse("2026-11-20T18:15:00Z"), new float[] {182f, 1.8f, 120f, 82f, 45f}, new float[] {0.71f}, true, 14);
        Fixtures.assertSameJson(Fixtures.load("predictions_request.json"), new JSONObject().put("predictions",
                new JSONArray().put(p)));
        assertEquals("[182,1.8,120,82,45]", p.getJSONArray("inputs").toString());
        assertEquals("[0.71]", p.getJSONArray("output").toString());
    }

    @Test public void featuresFromRecentReadings() {
        Instant now = Instant.parse("2026-11-20T18:15:00Z");
        List<Reading> r = new ArrayList<>();
        r.add(Reading.point(ClientIds.random(), Metric.BLOOD_GLUCOSE, now.minusSeconds(45 * 60), 150, "after_meal", null, "manual"));
        r.add(Reading.point(ClientIds.random(), Metric.BLOOD_GLUCOSE, now.minusSeconds(30 * 60), 155, null, null, "device"));
        r.add(Reading.point(ClientIds.random(), Metric.BLOOD_GLUCOSE, now.minusSeconds(15 * 60), 164, null, null, "device"));
        r.add(Reading.point(ClientIds.random(), Metric.BLOOD_GLUCOSE, now, 182, null, null, "device"));
        Instant b = Buckets.start(now);
        r.add(Reading.stepsBucket("s1", b.minusSeconds(900), b, 80, null));
        r.add(Reading.stepsBucket("s2", b.minusSeconds(1800), b.minusSeconds(900), 40, null));
        r.add(Reading.stepsBucket("s3", b.minusSeconds(7200), b.minusSeconds(6300), 999, null));   // too old
        r.add(Reading.heartRateBucket("h1", b.minusSeconds(900), b, 84, 70, 99, 100, null));
        r.add(Reading.heartRateBucket("h2", b.minusSeconds(1800), b.minusSeconds(900), 79, 70, 90, 100, null));
        float[] f = Features.compute(Features.SPEC_2, r, now);
        assertEquals(182f, f[0], 0f);
        assertEquals(0.9f, f[1], 0.001f);      // 155 to 182 over 30 minutes, least squares
        assertEquals(120f, f[2], 0f);
        assertEquals(81.5f, f[3], 0.001f);
        assertEquals(45f, f[4], 0f);
    }

    @Test public void missingInputsMeanNoRun() {
        Instant now = Instant.parse("2026-11-20T18:15:00Z");
        assertNull(Features.compute(Features.SPEC_2, Collections.<Reading>emptyList(), now));
        List<Reading> onlyGlucose = Collections.singletonList(
                Reading.point("g", Metric.BLOOD_GLUCOSE, now, 120, null, null, "manual"));
        assertNull(Features.compute(Features.SPEC_2, onlyGlucose, now));   // no heart rate in the last hour
        assertArrayEquals(new float[] {120f, 0f, 720f}, Features.compute(
                Arrays.asList("glucose_last", "glucose_slope_30m", "minutes_since_meal"), onlyGlucose, now), 0f);
    }

    @Test public void noStepsSourceIsMissingNotZero() {
        Instant now = Instant.parse("2026-11-20T18:15:00Z");
        List<Reading> r = Collections.singletonList(Reading.point("g", Metric.BLOOD_GLUCOSE, now, 120, null, null, "manual"));
        List<String> names = Arrays.asList("glucose_last", "steps_60m");
        assertArrayEquals(new float[] {120f, 0f}, Features.compute(names, r, now), 0f);   // a source, no steps: 0
        assertNull(Features.compute(names, r, now, Collections.singleton(Metric.STEPS)));  // no source: no run
    }

    @Test public void nudgeThresholdAndCooldown() {
        Instant now = Instant.parse("2026-11-20T18:15:00Z");
        assertTrue(NudgePolicy.shouldNudge(new float[] {0.71f}, 0.6, null, now));
        assertFalse(NudgePolicy.shouldNudge(new float[] {0.59f}, 0.6, null, now));
        assertFalse(NudgePolicy.shouldNudge(new float[] {0.9f}, 0.6, now.minusSeconds(3600), now));
        assertTrue(NudgePolicy.shouldNudge(new float[] {0.9f}, 0.6, now.minusSeconds(7200), now));
    }

    @Test public void aParkinsonsModelReadsTheLastHourOfTheWrist() throws Exception {
        JSONObject o = Fixtures.load("models_response.json").getJSONArray("models").getJSONObject(0);
        o.put("pack_id", "parkinsons").put("family", "parkinsons-risk").put("model_id", "parkinsons-risk-demo-v1")
                .put("feature_spec_version", 3).put("inputs", new JSONArray(Features.SPEC_3));
        ModelAssignment m = ModelAssignment.parse(o);
        assertEquals(ModelDecision.DOWNLOAD, ModelDecision.decide(m, null, null, null, Features.SUPPORTED_SPECS, "1.0.0"));
        assertTrue(Features.needsWrist(m.inputs));
        assertFalse(Features.needsWrist(Features.SPEC_2));
        Instant now = Instant.parse("2026-11-14T15:00:00Z");
        List<Reading> none = Collections.emptyList();
        double[] hour = {0.07, 0.06, 0.17, 0.12, 0.011, 0.014, 0.157};
        assertArrayEquals(new float[] {0.07f, 0.06f, 0.17f, 0.12f, 0.011f, 0.014f, 0.157f},
                Features.compute(m.inputs, none, now, Collections.<String>emptySet(), hour), 0f);
        assertNull(Features.compute(m.inputs, none, now, Collections.<String>emptySet(), null));   // no watch data
        hour[6] = Double.NaN;   // no movement at all: tremor_ratio is undefined
        assertNull(Features.compute(m.inputs, none, now, Collections.<String>emptySet(), hour));
    }
}
