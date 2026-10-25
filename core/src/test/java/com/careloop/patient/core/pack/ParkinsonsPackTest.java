package com.careloop.patient.core.pack;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.careloop.patient.core.contract.Fixtures;
import com.careloop.patient.core.plan.BackendPlan;
import com.careloop.patient.core.plan.CarePlan;
import com.careloop.patient.core.reading.Reading;

import org.json.JSONObject;
import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The Parkinson's pack the app bundles for the demo, which is the Backend's packs/parkinsons.json unchanged: its
 * question types, its fall rule as the Backend writes it, and the answers the Backend takes.
 */
public class ParkinsonsPackTest {
    private static Pack pack() throws Exception {
        File f = new File("../app/src/main/assets/demo/packs/parkinsons.json");
        return Pack.parse(new JSONObject(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8)));
    }

    private static Answers answers(Object offEpisodes, Object tremor, Object freezing, Object fall, Object onTime) {
        Answers a = new Answers();
        a.set("off_episodes", offEpisodes);
        a.set("tremor", tremor);
        a.set("freezing", freezing);
        a.set("fall", fall);
        a.set("meds_on_time", onTime);
        return a;
    }

    @Test public void theBackendsPackAsTheAppReadsIt() throws Exception {
        Pack p = pack();
        assertEquals("parkinsons", p.id);
        assertEquals(LocalTime.of(20, 0), p.askTime);
        assertEquals("parkinsons-risk", p.modelFamily);
        assertEquals(Arrays.asList(Question.SCALE_0_3, Question.SCALE_0_3, Question.YES_NO, Question.YES_NO, Question.YES_NO),
                Arrays.asList(p.questions.stream().map(q -> q.type).toArray()));
        for (Question q : p.questions) assertTrue(q.id, q.isSupported());
    }

    @Test public void thePhoneReadsStepsSleepAndRestingHeartRate() throws Exception {
        CarePlan plan = CarePlan.parse(BackendPlan.toAppShape(Fixtures.load("care_plan_response.json"),
                ZoneId.of("America/New_York"), Instant.parse("2026-11-14T15:00:00Z")));
        assertEquals(Arrays.asList("steps", "sleep_session", "resting_heart_rate"), Arrays.asList(plan.metrics().toArray()));
    }

    @Test public void scaleAndYesNoAnswersAreChecked() throws Exception {
        List<Question> qs = pack().questions;
        assertTrue(answers(1.0, 2.0, false, false, true).problems(qs).isEmpty());
        assertEquals(Collections.singletonList("tremor"), answers(1.0, 4.0, false, false, true).problems(qs));
        assertEquals(Collections.singletonList("off_episodes"), answers(1.5, 2.0, false, false, true).problems(qs));
        assertEquals(Collections.singletonList("freezing"), answers(1.0, 2.0, "yes", false, true).problems(qs));
        assertEquals(Collections.singletonList("meds_on_time"), answers(1.0, 2.0, false, false, null).problems(qs));
    }

    @Test public void theResponseIsTheBackendsShape() throws Exception {
        JSONObject body = CheckInResponse.item("b7d2...uuid", pack(), Instant.parse("2026-11-14T01:02:00Z"),
                CheckInResponse.TRIGGER_DAILY, answers(1.0, 2.0, false, false, true));
        Fixtures.assertSameJson(Fixtures.load("responses_request_parkinsons.json"), body);
        assertEquals(Long.class, body.getJSONObject("answers").get("tremor").getClass());   // 2, not 2.0
    }

    @Test public void aFallShowsHelpWithTheBackendsRule() throws Exception {
        SafetyRule fall = pack().safetyRules.get(0);
        assertEquals("FALL_REPORTED", fall.id);
        assertEquals("fall == yes", fall.when);
        assertTrue(SafetyRuleEvaluator.isValid(fall.when));
        assertTrue(SafetyRuleEvaluator.matches(fall.when, answers(0.0, 0.0, false, true, true).facts()));
        assertFalse(SafetyRuleEvaluator.matches(fall.when, answers(0.0, 0.0, false, false, true).facts()));
        assertFalse(SafetyRuleEvaluator.matches(fall.when, new Answers().facts()));   // no answer: never fires
    }

    @Test public void theBackendsBloodPressureNamesAreFacts() {
        Reading bp = Reading.bloodPressure("c", Instant.parse("2026-11-14T12:30:00Z"), 185, 95, null, Reading.ENTRY_MANUAL);
        Map<String, Object> facts = new HashMap<>(bp.facts());
        assertTrue(SafetyRuleEvaluator.matches("systolic_bp > 180", facts));   // packs/hypertension.json on the Backend
        assertTrue(SafetyRuleEvaluator.matches("systolic_mmhg >= 180", facts));
    }
}
