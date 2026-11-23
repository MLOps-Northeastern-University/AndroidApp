package com.careloop.patient.core.pack;

import com.careloop.patient.core.json.Js;

import org.json.JSONException;
import org.json.JSONObject;

import java.time.Instant;

/** One questionnaire response for POST /v1/me/responses (endpoint 6). One per pack per check-in. */
public final class CheckInResponse {
    public static final String TRIGGER_DAILY = "daily";
    public static final String TRIGGER_CARE_TEAM = "care_team_request";
    public static final String TRIGGER_PATIENT = "patient";
    /** One of the few random movement prompts a day (see PromptTimes). */
    public static final String TRIGGER_PROMPT = "random_prompt";
    /** Asked right after the patient logged a dose. */
    public static final String TRIGGER_AFTER_DOSE = "after_dose";

    public static final int MAX_PER_CALL = 1;

    private CheckInResponse() {}

    /**
     * The body of POST /v1/me/responses (endpoint 6): one pack's answers. The Backend reads condition (the pack
     * id), answered_at, and answers, and checks the answers against the pack. client_id, pack_version, and trigger
     * are extra for now; client_id makes a repeated send safe once the Backend keeps the first copy. A pack that
     * asks about one hour also sends period_start, the UTC hour the answers describe (the last full hour), so the
     * Backend can match them with that hour's prediction.
     */
    public static JSONObject item(String clientId, Pack pack, Instant answeredAt, String trigger, Answers answers)
            throws JSONException {
        return item(clientId, pack, answeredAt, trigger, answers, Pack.lastFullHour(answeredAt));
    }

    /**
     * The same, about a named hour: a prompt asked about 2 to 3 pm and was answered at 4:10, so the answers are
     * still about 2 to 3 pm. The hour may not be after the answer.
     */
    public static JSONObject item(String clientId, Pack pack, Instant answeredAt, String trigger, Answers answers,
                                  Instant hour) throws JSONException {
        if (!TRIGGER_DAILY.equals(trigger) && !TRIGGER_CARE_TEAM.equals(trigger) && !TRIGGER_PATIENT.equals(trigger)
                && !TRIGGER_PROMPT.equals(trigger) && !TRIGGER_AFTER_DOSE.equals(trigger)) {
            throw new IllegalArgumentException("unknown trigger");
        }
        JSONObject o = new JSONObject();
        o.put("condition", pack.id);
        o.put("answered_at", Js.iso(answeredAt));
        if (pack.asksAboutOneHour()) {
            if (hour == null || hour.isAfter(answeredAt)) throw new IllegalArgumentException("hour after the answer");
            o.put("period_start", Js.iso(hour.truncatedTo(java.time.temporal.ChronoUnit.HOURS)));
        }
        o.put("answers", answers.toJson(pack));
        o.put("client_id", clientId);
        o.put("pack_version", pack.version);
        o.put("trigger", trigger);
        return o;
    }
}
