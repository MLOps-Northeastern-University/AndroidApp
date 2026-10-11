package com.careloop.patient.core.pack;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class SafetyRuleEvaluatorTest {
    private static Map<String, Object> facts(Object... kv) {
        Map<String, Object> m = new HashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    @Test public void contractExampleRule() {
        assertTrue(SafetyRuleEvaluator.matches("glucose_mg_dl > 300", facts("glucose_mg_dl", 318.0)));
        assertFalse(SafetyRuleEvaluator.matches("glucose_mg_dl > 300", facts("glucose_mg_dl", 300.0)));
    }

    @Test public void missingFactNeverFires() {
        assertFalse(SafetyRuleEvaluator.matches("glucose_mg_dl > 300", facts()));
        assertFalse(SafetyRuleEvaluator.matches("not glucose_mg_dl > 300", facts()));
        assertFalse(SafetyRuleEvaluator.matches("not (glucose_mg_dl > 300 and spo2_pct < 92)", facts("spo2_pct", 89.0)));
        assertTrue(SafetyRuleEvaluator.matches("not (glucose_mg_dl > 300 and spo2_pct < 92)", facts("spo2_pct", 95.0)));
        assertTrue(SafetyRuleEvaluator.matches("glucose_mg_dl > 300 or spo2_pct < 92", facts("spo2_pct", 89.0)));
        assertFalse(SafetyRuleEvaluator.matches("glucose_mg_dl > 300 and spo2_pct < 92", facts("spo2_pct", 89.0)));
    }

    @Test public void andOrAndParentheses() {
        String bp = "systolic_mmhg > 180 or diastolic_mmhg > 120";
        assertTrue(SafetyRuleEvaluator.matches(bp, facts("systolic_mmhg", 186.0, "diastolic_mmhg", 100.0)));
        assertTrue(SafetyRuleEvaluator.matches(bp, facts("diastolic_mmhg", 125.0)));
        assertFalse(SafetyRuleEvaluator.matches(bp, facts("systolic_mmhg", 150.0, "diastolic_mmhg", 95.0)));
        String low = "(glucose_mg_dl < 70) && answers.symptoms contains 'Shaky'";
        assertTrue(SafetyRuleEvaluator.matches(low,
                facts("glucose_mg_dl", 62.0, "answers.symptoms", Arrays.asList("Shaky", "Very thirsty"))));
        assertFalse(SafetyRuleEvaluator.matches(low, facts("glucose_mg_dl", 62.0, "answers.symptoms",
                Collections.singletonList("None"))));
    }

    @Test public void answersByBareIdAndStrings() {
        assertTrue(SafetyRuleEvaluator.matches("meal_size == \"Large\"", facts("answers.meal_size", "large")));
        assertTrue(SafetyRuleEvaluator.matches("answers.meal_size != 'Small'", facts("answers.meal_size", "Large")));
        assertTrue(SafetyRuleEvaluator.matches("pain >= 8", facts("answers.pain", 9.0)));
    }

    @Test public void negativeNumbersAndNot() {
        assertTrue(SafetyRuleEvaluator.matches("slope < -2", facts("slope", -3.5)));
        assertTrue(SafetyRuleEvaluator.matches("not (spo2_pct >= 92)", facts("spo2_pct", 89.0)));
    }

    @Test public void badExpressionsNeverFire() {
        for (String bad : new String[] {"", "glucose_mg_dl >", "(glucose_mg_dl > 3", "glucose_mg_dl > 300 extra",
                "glucose # 2", "'open"}) {
            assertFalse(bad, SafetyRuleEvaluator.matches(bad, facts("glucose_mg_dl", 999.0)));
            assertFalse(bad, SafetyRuleEvaluator.isValid(bad));
        }
        assertTrue(SafetyRuleEvaluator.isValid("glucose_mg_dl > 300"));
    }

    @Test public void mostUrgentFirst() {
        SafetyRule info = new SafetyRule("I", "glucose_mg_dl > 200", SafetyRule.SHOW_INFO, null, null);
        SafetyRule team = new SafetyRule("T", "glucose_mg_dl > 300", SafetyRule.SHOW_CALL_CARE_TEAM, null, null);
        SafetyRule er = new SafetyRule("E", "glucose_mg_dl > 400", SafetyRule.SHOW_CALL_911, null, null);
        List<SafetyRule> m = SafetyRuleEvaluator.matching(Arrays.asList(info, team, er), facts("glucose_mg_dl", 450.0));
        assertEquals(Arrays.asList("E", "T", "I"), Arrays.asList(m.get(0).id, m.get(1).id, m.get(2).id));
    }

    @Test public void namesAreTheFactsAnExpressionReads() {
        assertEquals(new java.util.HashSet<>(Arrays.asList("systolic_mmhg", "diastolic_mmhg", "answers.headache")),
                SafetyRuleEvaluator.names("(systolic_mmhg >= 180 or diastolic_mmhg >= 120) and answers.headache >= 7"));
        assertEquals(Collections.singleton("answers.symptoms"),
                SafetyRuleEvaluator.names("not answers.symptoms contains \"Confused\""));
        assertTrue(SafetyRuleEvaluator.names("glucose_mg_dl >").isEmpty());   // does not parse
    }
}
