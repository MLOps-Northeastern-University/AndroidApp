package com.careloop.patient.core.pack;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.careloop.patient.core.model.ModelBodies;

import org.json.JSONObject;
import org.junit.Test;

import java.time.Instant;

/** A pack that asks about one hour: its check-ins send period_start and its predictions hour_start, the same hour. */
public class HourlyPackTest {
    private static Pack pack(String period) throws Exception {
        JSONObject q = new JSONObject().put("ask", "daily 20:00").put("questions", new org.json.JSONArray()
                .put(new JSONObject().put("id", "kinesia").put("type", "choice").put("text", "How was your movement?")
                        .put("options", new org.json.JSONArray().put("Normal").put("Slight"))));
        if (period != null) q.put("period", period);
        return Pack.parse(new JSONObject().put("id", "parkinsons").put("version", 2)
                .put("metrics", new org.json.JSONArray().put("steps")).put("questionnaire", q));
    }

    private static Answers answers() {
        Answers a = new Answers();
        a.set("kinesia", "Slight");
        return a;
    }

    @Test public void thePeriodIsReadFromTheQuestionnaire() throws Exception {
        assertTrue(pack("hour").asksAboutOneHour());
        assertFalse(pack(null).asksAboutOneHour());
    }

    @Test public void theLastFullHourIsTheHourBefore() {
        assertEquals(Instant.parse("2026-11-14T13:00:00Z"), Pack.lastFullHour(Instant.parse("2026-11-14T14:37:12.345Z")));
        assertEquals(Instant.parse("2026-11-14T13:00:00Z"), Pack.lastFullHour(Instant.parse("2026-11-14T14:00:00Z")));
        assertEquals(Instant.parse("2026-11-13T23:00:00Z"), Pack.lastFullHour(Instant.parse("2026-11-14T00:20:00Z")));
    }

    @Test public void anHourlyCheckInSendsTheHourItIsAbout() throws Exception {
        JSONObject body = CheckInResponse.item("c1", pack("hour"), Instant.parse("2026-11-14T15:20:00Z"),
                CheckInResponse.TRIGGER_PATIENT, answers());
        assertEquals("2026-11-14T14:00:00Z", body.getString("period_start"));
        assertEquals("2026-11-14T15:20:00Z", body.getString("answered_at"));
    }

    @Test public void aDailyCheckInSendsNoPeriod() throws Exception {
        JSONObject body = CheckInResponse.item("c1", pack(null), Instant.parse("2026-11-14T15:20:00Z"),
                CheckInResponse.TRIGGER_DAILY, answers());
        assertFalse(body.has("period_start"));
    }

    @Test public void aPredictionSendsTheHourItScored() throws Exception {
        Instant made = Instant.parse("2026-11-14T15:05:00Z");
        JSONObject p = ModelBodies.prediction("p1", "pd-v1", "parkinsons", made, Pack.lastFullHour(made),
                new float[]{1f}, new float[]{0.4f}, false, 3);
        assertEquals("2026-11-14T14:00:00Z", p.getString("hour_start"));
        JSONObject rolling = ModelBodies.prediction("p2", "pd-v1", "parkinsons", made, new float[]{1f},
                new float[]{0.4f}, false, 3);
        assertFalse(rolling.has("hour_start"));
    }

    @Test public void aCheckInAndThePredictionForItsHourMatch() throws Exception {
        Instant answered = Instant.parse("2026-11-14T15:48:00Z"), scored = Instant.parse("2026-11-14T15:02:00Z");
        JSONObject checkIn = CheckInResponse.item("c1", pack("hour"), answered, CheckInResponse.TRIGGER_PATIENT, answers());
        JSONObject prediction = ModelBodies.prediction("p1", "pd-v1", "parkinsons", scored, Pack.lastFullHour(scored),
                new float[]{1f}, new float[]{0.4f}, false, 3);
        assertEquals(checkIn.getString("period_start"), prediction.getString("hour_start"));
    }
}
