package com.careloop.patient.core.pack;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.careloop.patient.core.contract.Fixtures;
import com.careloop.patient.core.plan.CarePlan;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;

public class AnswersTest {
    private static CarePlan plan() throws Exception {
        return CarePlan.parse(Fixtures.load("care_plan.json"));
    }

    @Test public void responseMatchesContract() throws Exception {
        Pack pack = plan().pack("diabetes_t2");
        Answers a = new Answers();
        a.set("meal_size", "Large");
        a.set("symptoms", Collections.singletonList("Very thirsty"));
        JSONObject body = new JSONObject().put("responses", new JSONArray().put(CheckInResponse.item("a9f3...uuid",
                pack, Instant.parse("2026-11-14T01:02:00Z"), CheckInResponse.TRIGGER_DAILY, a)));
        Fixtures.assertSameJson(Fixtures.load("responses_request.json"), body);
    }

    @Test public void problemsListsUnansweredAndInvalid() throws Exception {
        CarePlan p = plan();
        Answers a = new Answers();
        assertEquals(Arrays.asList("meal_size", "symptoms"), a.problems(p.questions()));
        a.set("meal_size", "Huge");
        a.set("symptoms", Collections.<String>emptyList());
        assertEquals(Arrays.asList("meal_size", "symptoms"), a.problems(p.questions()));
        a.set("meal_size", "Small");
        a.set("symptoms", Arrays.asList("Shaky", "None"));
        assertTrue(a.problems(p.questions()).isEmpty());
    }

    @Test public void numberAndTextQuestions() {
        Question n = new Question("pain", Question.NUMBER, "Pain?", null, 0.0, 10.0, null);
        Question t = new Question("notes", Question.TEXT, "Anything else?", null, null, null, null);
        Answers a = new Answers();
        a.set("pain", 11.0);
        a.set("notes", " ");
        assertEquals(Arrays.asList("pain", "notes"), a.problems(Arrays.asList(n, t)));
        a.set("pain", 7.0);
        a.set("notes", "Tired after lunch");
        assertTrue(a.problems(Arrays.asList(n, t)).isEmpty());
        assertEquals(7.0, (Double) a.facts().get("answers.pain"), 0.0);
    }

    @Test(expected = IllegalArgumentException.class)
    public void unknownTriggerIsRefused() throws Exception {
        CheckInResponse.item("x", plan().pack("diabetes_t2"), Instant.now(), "whenever", new Answers());
    }

    @Test public void twoPacksShareQuestionsOnce() throws Exception {
        Question shared = new Question("symptoms", Question.MULTI, "Any of these?", Arrays.asList("A", "None"), null, null, null);
        Question bp = new Question("headache", Question.CHOICE, "Headache?", Arrays.asList("No", "Yes"), null, null, null);
        Pack p1 = plan().pack("diabetes_t2");
        Pack p2 = new Pack("hypertension", 1, Collections.singletonList("blood_pressure"), "daily 20:00",
                Arrays.asList(shared, bp), Collections.<SafetyRule>emptyList(), null, Collections.<String, Nudge>emptyMap());
        CarePlan two = new CarePlan(1, plan().patient, plan().monitoring, plan().careTeam, plan().conditions,
                Arrays.asList(p1, p2), plan().prescription, plan().appointments, plan().settings);
        assertEquals(Arrays.asList("meal_size", "symptoms", "headache"),
                Arrays.asList(two.questions().get(0).id, two.questions().get(1).id, two.questions().get(2).id));
        Answers a = new Answers();
        a.set("meal_size", "Medium");
        a.set("symptoms", Collections.singletonList("None"));
        a.set("headache", "No");
        assertEquals(2, a.toJson(p1).length());
        assertEquals(2, a.toJson(p2).length());
        assertTrue(a.toJson(p2).has("symptoms"));
    }
}
