package com.careloop.patient.core.pack;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;

/** The few-taps movement check-in gives the Parkinson's pack's own options, by score. */
public class QuickCheckInTest {
    private static Pack parkinsons() throws Exception {
        File f = new File("../app/src/main/assets/demo/packs/parkinsons.json");
        return Pack.parse(new JSONObject(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8)));
    }

    private static QuickCheckIn quick() throws Exception {
        QuickCheckIn q = QuickCheckIn.of(Collections.singletonList(parkinsons()));
        assertNotNull(q);
        return q;
    }

    @Test public void stiffAndBotheredIsMinusTwoWithItsShakingFreezingAndFall() throws Exception {
        QuickCheckIn q = quick();
        QuickCheckIn.Reply r = new QuickCheckIn.Reply();
        r.movement = -QuickCheckIn.BOTHERED;
        r.tremor = QuickCheckIn.TREMOR_SLIGHT;
        r.froze = true;
        r.fell = false;
        Answers a = q.answers(r);
        assertEquals("Discomforting akinesia (stiff and slow)", a.get("kinesia"));
        assertEquals("Slight", a.get("tremor"));
        assertEquals("Yes", a.get("freezing"));
        assertEquals("No", a.get("fall"));
        assertTrue(a.problems(q.pack.questions).isEmpty());
    }

    @Test public void everyMovementAnswerIsAnOptionOfThePack() throws Exception {
        QuickCheckIn q = quick();
        for (int s = -3; s <= 3; s++) {
            QuickCheckIn.Reply r = new QuickCheckIn.Reply();
            r.movement = s;
            String option = (String) q.answers(r).get("kinesia");
            assertEquals(Integer.valueOf(s), q.kinesia.scores.get(q.kinesia.options.indexOf(option)));
        }
        assertEquals("Severe dyskinesia (extra movement I couldn't control)",
                q.kinesia.optionScored(QuickCheckIn.SEVERE));
    }

    @Test public void asleepSendsOnlyAsleep() throws Exception {
        QuickCheckIn q = quick();
        assertTrue(q.asksAsleep());
        QuickCheckIn.Reply r = new QuickCheckIn.Reply();
        r.asleep = true;
        Answers a = q.answers(r);
        assertEquals("Asleep", a.get("kinesia"));
        assertEquals(1, a.asMap().size());
    }

    @Test public void aGoodHourTappedFromTheNotificationIsKinesiaAlone() throws Exception {
        QuickCheckIn.Reply r = new QuickCheckIn.Reply();
        r.movement = 0;
        Answers a = quick().answers(r);
        assertEquals("Good", a.get("kinesia"));
        assertFalse(a.has("tremor"));
        assertFalse(a.has("fall"));
    }

    @Test public void onlyAnHourlyPackWithAScoredKinesiaFits() throws Exception {
        JSONObject unscored = new JSONObject().put("id", "x").put("version", 1)
                .put("questionnaire", new JSONObject().put("period", "hour").put("questions", new org.json.JSONArray()
                        .put(new JSONObject().put("id", "kinesia").put("type", "choice")
                                .put("options", new org.json.JSONArray().put("Good").put("Bad")))));
        assertNull(QuickCheckIn.of(Collections.singletonList(Pack.parse(unscored))));
        JSONObject daily = new JSONObject(new String(Files.readAllBytes(
                new File("../app/src/main/assets/demo/packs/parkinsons.json").toPath()), StandardCharsets.UTF_8));
        daily.getJSONObject("questionnaire").remove("period");
        assertNull(QuickCheckIn.of(Collections.singletonList(Pack.parse(daily))));
    }
}
