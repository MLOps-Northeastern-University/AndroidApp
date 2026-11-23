package com.careloop.patient.core.api;

import com.careloop.patient.core.json.Js;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * A message in the patient's thread from GET /v1/me/messages (endpoint 8): from the care team, or the patient's
 * own (sender "patient", written in the app with POST /v1/me/messages).
 */
public final class Message {
    public static final String NUDGE = "nudge";
    public static final String REVIEW = "review";
    public static final String REQUEST_UPDATE = "request_update";
    public static final String APPOINTMENT = "appointment";
    public static final String LAB_RESULT = "lab_result";
    public static final String CHECKIN_REQUEST = "checkin_request";
    public static final String PATIENT = "patient";

    public static final String SENDER_CARE_TEAM = "care_team";
    public static final String SENDER_PATIENT = "patient";
    /** The longest message the patient can write (the Backend's limit). */
    public static final int MAX_BODY = 1000;
    /** A patient's message kept on the phone until the server has it: "local:" and its client_id. */
    public static final String LOCAL_PREFIX = "local:";

    public final String id;
    public final String type;
    public final Instant createdAt;
    public final String title;
    public final String body;
    public final String open;   // the screen named in "action": {"open": ...}, or null
    public final String sender;   // SENDER_CARE_TEAM (also when the server says nothing) or SENDER_PATIENT
    public final String clientId; // the patient's messages only

    public Message(String id, String type, Instant createdAt, String title, String body, String open) {
        this(id, type, createdAt, title, body, open, SENDER_CARE_TEAM, null);
    }

    public Message(String id, String type, Instant createdAt, String title, String body, String open, String sender,
                   String clientId) {
        this.id = id;
        this.type = type;
        this.createdAt = createdAt;
        this.title = title == null ? "" : title;
        this.body = body == null ? "" : body;
        this.open = open;
        this.sender = SENDER_PATIENT.equals(sender) ? SENDER_PATIENT : SENDER_CARE_TEAM;
        this.clientId = clientId;
    }

    public static Message parse(JSONObject o) {
        JSONObject action = Js.obj(o, "action");
        return new Message(Js.str(o, "id"), Js.str(o, "type"), Js.instant(o, "created_at"), Js.str(o, "title"),
                Js.str(o, "body"), action == null ? null : Js.str(action, "open"), Js.str(o, "sender"),
                Js.str(o, "client_id"));
    }

    public boolean fromPatient() { return SENDER_PATIENT.equals(sender); }

    /** Kept on the phone and not on the server yet. */
    public boolean isLocal() { return id != null && id.startsWith(LOCAL_PREFIX); }

    /** The Backend titles a care team member's note "Message from Dr Rivera". */
    public static final String STAFF_TITLE_PREFIX = "Message from ";

    /**
     * A note written by a person, shown as a chat bubble: the patient's, or one a care team member wrote in the care
     * portal. The rest (nudges, reviews, appointment, lab and request updates) are shown as updates.
     */
    public boolean isChat() {
        return fromPatient() || REVIEW.equals(type) && title.startsWith(STAFF_TITLE_PREFIX);
    }

    /** Who wrote a care team note ("Dr Rivera"), or null. */
    public String author() {
        return !fromPatient() && title.startsWith(STAFF_TITLE_PREFIX) ? title.substring(STAFF_TITLE_PREFIX.length()).trim() : null;
    }

    /** The body of POST /v1/me/messages. */
    public static JSONObject sendBody(String clientId, String text) throws org.json.JSONException {
        return new JSONObject().put("client_id", clientId).put("body", text);
    }

    /** The patient's message as the phone keeps it until the server has it: the server's shape, a local id. */
    public static JSONObject local(String clientId, String text, Instant at) throws org.json.JSONException {
        return new JSONObject().put("id", LOCAL_PREFIX + clientId).put("type", PATIENT).put("sender", SENDER_PATIENT)
                .put("client_id", clientId).put("title", "").put("body", text).put("created_at", Js.iso(at))
                .put("action", JSONObject.NULL);
    }

    public static final class Page {
        public final List<Message> messages;
        public final boolean hasMore;

        public Page(List<Message> messages, boolean hasMore) {
            this.messages = Collections.unmodifiableList(new ArrayList<>(messages));
            this.hasMore = hasMore;
        }

        public static Page parse(JSONObject o) {
            List<Message> out = new ArrayList<>();
            JSONArray a = Js.arr(o, "messages");
            for (int i = 0; i < a.length(); i++) out.add(Message.parse(a.optJSONObject(i)));
            return new Page(out, Js.bool(o, "has_more", false));
        }
    }
}
