package com.careloop.patient.safety;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.careloop.patient.core.pack.SafetyRule;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.time.Duration;
import java.time.Instant;

/** A blood sugar that stays high alerts once an hour, not with every new reading. */
@RunWith(AndroidJUnit4.class)
public class RepeatAlertTest {
    private static final SafetyRule HIGH = new SafetyRule("GLUCOSE_VERY_HIGH", "glucose_mg_dl > 300",
            SafetyRule.SHOW_CALL_CARE_TEAM, null, null);
    private static final SafetyRule VERY_LOW = new SafetyRule("GLUCOSE_VERY_LOW", "glucose_mg_dl < 54",
            SafetyRule.SHOW_CALL_911, null, null);
    private static final SafetyRule BP = new SafetyRule("BP_CRISIS", "systolic_mmhg >= 180",
            SafetyRule.SHOW_CALL_CARE_TEAM, null, null);

    private static JSONObject alerted(SafetyRule r, Instant at) throws Exception {
        return new JSONObject().put("rule", r.id).put("urgency", r.urgency()).put("at_ms", at.toEpochMilli());
    }

    @Test public void theSameRuleWaitsAnHour() throws Exception {
        Instant t = Instant.parse("2026-11-14T10:00:00Z");
        assertTrue(Safety.shouldAlert(HIGH, null, t));
        JSONObject last = alerted(HIGH, t);
        assertFalse(Safety.shouldAlert(HIGH, last, t.plus(Duration.ofMinutes(15))));
        assertFalse(Safety.shouldAlert(HIGH, last, t.plus(Duration.ofMinutes(59))));
        assertTrue(Safety.shouldAlert(HIGH, last, t.plus(Duration.ofHours(1))));
    }

    @Test public void aDifferentOrMoreUrgentRuleAlertsAtOnce() throws Exception {
        Instant t = Instant.parse("2026-11-14T10:00:00Z");
        JSONObject last = alerted(HIGH, t);
        assertTrue(Safety.shouldAlert(VERY_LOW, last, t.plus(Duration.ofMinutes(5))));
        assertTrue(Safety.shouldAlert(BP, last, t.plus(Duration.ofMinutes(5))));
        assertTrue(Safety.shouldAlert(HIGH, alerted(VERY_LOW, t), t.plus(Duration.ofMinutes(5))));
    }
}
