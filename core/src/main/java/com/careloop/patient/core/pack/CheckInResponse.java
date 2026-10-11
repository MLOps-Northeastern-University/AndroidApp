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

    public static final int MAX_PER_CALL = 50;

    private CheckInResponse() {}

    public static JSONObject item(String clientId, Pack pack, Instant answeredAt, String trigger, Answers answers)
            throws JSONException {
        if (!TRIGGER_DAILY.equals(trigger) && !TRIGGER_CARE_TEAM.equals(trigger) && !TRIGGER_PATIENT.equals(trigger)) {
            throw new IllegalArgumentException("unknown trigger");
        }
        JSONObject o = new JSONObject();
        o.put("client_id", clientId);
        o.put("pack_id", pack.id);
        o.put("pack_version", pack.version);
        o.put("answered_at", Js.iso(answeredAt));
        o.put("trigger", trigger);
        o.put("answers", answers.toJson(pack));
        return o;
    }
}
