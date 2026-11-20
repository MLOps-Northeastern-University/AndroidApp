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
 * The Parkinson's pack the app bundles for the demo, which is the Backend's packs/parkinsons.json (version 2)
 * unchanged: hourly choice questions with kinesia scored -3 to 3, its fall rule as the Backend writes it, and the
 * answers the Backend takes.
 */
public class ParkinsonsPackTest {
    private static Pack pack() throws Exception {
        File f = new File("../app/src/main/assets/demo/packs/parkinsons.json");
        return Pack.parse(new JSONObject(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8)));
    }

    private static Answers answers(Object kinesia, Object tremor, Object freezing, Object fall) {
        Answers a = new Answers();
        a.set("kinesia", kinesia);
        a.set("tremor", tremor);
        a.set("freezing", freezing);
        a.set("fall", fall);
        return a;
    }

    @Test public void theBackendsPackAsTheAppReadsIt() throws Exception {
        Pack p = pack();
        assertEquals("parkinsons", p.id);
        assertEquals(LocalTime.of(20, 0), p.askTime);
        assertEquals("parkinsons-risk", p.modelFamily);
        assertEquals(2, p.version);
        assertTrue(p.asksAboutOneHour());
        assertEquals(Arrays.asList("kinesia", "tremor", "freezing", "fall"),
                Arrays.asList(p.questions.stream().map(q -> q.id).toArray()));
        for (Question q : p.questions) assertEquals(Question.CHOICE, q.type);
        assertEquals(Arrays.asList(-3, -2, -1, 0, 1, 2, 3, null), p.questions.get(0).scores);
        for (Question q : p.questions) assertTrue(q.id, q.isSupported());
    }

    @Test public void thePhoneReadsStepsSleepAndRestingHeartRate() throws Exception {
        CarePlan plan = CarePlan.parse(BackendPlan.toAppShape(Fixtures.load("care_plan_response.json"),
                ZoneId.of("America/New_York"), Instant.parse("2026-11-14T15:00:00Z")));
        assertEquals(Arrays.asList("steps", "sleep_session", "resting_heart_rate"), Arrays.asList(plan.metrics().toArray()));
    }

    @Test public void choiceAnswersAreChecked() throws Exception {
        List<Question> qs = pack().questions;
        assertTrue(answers("Good", "None", "No", "No").problems(qs).isEmpty());
        assertEquals(Collections.singletonList("kinesia"), answers("Fine", "None", "No", "No").problems(qs));
        assertEquals(Collections.singletonList("fall"), answers("Asleep", "Slight", "Yes", true).problems(qs));
    }

    @Test public void theResponseIsTheBackendsShape() throws Exception {
        JSONObject body = CheckInResponse.item("b7d2...uuid", pack(), Instant.parse("2026-11-14T01:02:00Z"),
                CheckInResponse.TRIGGER_PROMPT, answers("Slight akinesia (a little stiff or slow)", "Severe", "No", "No"));
        Fixtures.assertSameJson(Fixtures.load("responses_request_parkinsons.json"), body);
    }

    @Test public void aFallShowsHelpWithTheBackendsRule() throws Exception {
        SafetyRule fall = pack().safetyRules.get(0);
        assertEquals("FALL_REPORTED", fall.id);
        assertEquals("answers.fall == \"Yes\"", fall.when);
        assertTrue(SafetyRuleEvaluator.isValid(fall.when));
        assertTrue(SafetyRuleEvaluator.matches(fall.when, answers("Good", "None", "No", "Yes").facts()));
        assertFalse(SafetyRuleEvaluator.matches(fall.when, answers("Good", "None", "No", "No").facts()));
        assertFalse(SafetyRuleEvaluator.matches(fall.when, new Answers().facts()));   // no answer: never fires
    }

    @Test public void theBackendsBloodPressureNamesAreFacts() {
        Reading bp = Reading.bloodPressure("c", Instant.parse("2026-11-14T12:30:00Z"), 185, 95, null, Reading.ENTRY_MANUAL);
        Map<String, Object> facts = new HashMap<>(bp.facts());
        assertTrue(SafetyRuleEvaluator.matches("systolic_bp > 180", facts));   // packs/hypertension.json on the Backend
        assertTrue(SafetyRuleEvaluator.matches("systolic_mmhg >= 180", facts));
    }
}
