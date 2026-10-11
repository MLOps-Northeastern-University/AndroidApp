package com.careloop.patient.core.api;

import com.careloop.patient.core.json.Js;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** A patient request to the care team (endpoints 9 and 10). */
public final class PatientRequest {
    public static final String APPOINTMENT = "appointment";
    public static final String URGENT_APPOINTMENT = "urgent_appointment";
    public static final String CALL_BACK = "call_back";

    public static final String OPEN = "open";
    public static final String SCHEDULED = "scheduled";
    public static final String CALLED_BACK = "called_back";
    public static final String CLOSED = "closed";

    public static final int MAX_REASON = 500;
    public static final int MAX_PREFERRED_TIMES = 3;

    public final String requestId;      // null until the API accepted it
    public final String type;
    public final String status;
    public final Instant createdAt;
    public final Instant updatedAt;
    public final String appointmentId;  // set when scheduled
    public final String note;           // from the care team, may be null

    public PatientRequest(String requestId, String type, String status, Instant createdAt, Instant updatedAt,
                          String appointmentId, String note) {
        this.requestId = requestId;
        this.type = type;
        this.status = status == null ? OPEN : status;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        this.appointmentId = appointmentId;
        this.note = note;
    }

    public static PatientRequest parse(JSONObject o) {
        return new PatientRequest(Js.str(o, "request_id"), Js.str(o, "type"), Js.str(o, "status"),
                Js.instant(o, "created_at"), Js.instant(o, "updated_at"), Js.str(o, "appointment_id"), Js.str(o, "note"));
    }

    public static List<PatientRequest> parseList(JSONObject o) {
        List<PatientRequest> out = new ArrayList<>();
        JSONArray a = Js.arr(o, "requests");
        for (int i = 0; i < a.length(); i++) out.add(parse(a.optJSONObject(i)));
        return Collections.unmodifiableList(out);
    }

    /** The body of POST /v1/me/requests. */
    public static JSONObject createBody(String clientId, String type, String reason, List<Instant> preferredTimes)
            throws JSONException {
        if (!APPOINTMENT.equals(type) && !URGENT_APPOINTMENT.equals(type) && !CALL_BACK.equals(type)) {
            throw new IllegalArgumentException("unknown request type");
        }
        if (reason == null || reason.trim().isEmpty() || reason.length() > MAX_REASON) {
            throw new IllegalArgumentException("reason must be 1 to 500 characters");
        }
        if (preferredTimes != null && preferredTimes.size() > MAX_PREFERRED_TIMES) {
            throw new IllegalArgumentException("at most 3 preferred times");
        }
        JSONObject o = new JSONObject();
        o.put("client_id", clientId);
        o.put("type", type);
        o.put("reason", reason.trim());
        JSONArray t = new JSONArray();
        if (preferredTimes != null) for (Instant i : preferredTimes) t.put(Js.iso(i));
        o.put("preferred_times", t);
        return o;
    }
}
