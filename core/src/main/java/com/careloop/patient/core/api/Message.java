package com.careloop.patient.core.api;

import com.careloop.patient.core.json.Js;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** A message from GET /v1/me/messages (endpoint 8). */
public final class Message {
    public static final String NUDGE = "nudge";
    public static final String REVIEW = "review";
    public static final String REQUEST_UPDATE = "request_update";
    public static final String APPOINTMENT = "appointment";
    public static final String LAB_RESULT = "lab_result";
    public static final String CHECKIN_REQUEST = "checkin_request";

    public final String id;
    public final String type;
    public final Instant createdAt;
    public final String title;
    public final String body;
    public final String open;   // the screen named in "action": {"open": ...}, or null

    public Message(String id, String type, Instant createdAt, String title, String body, String open) {
        this.id = id;
        this.type = type;
        this.createdAt = createdAt;
        this.title = title == null ? "" : title;
        this.body = body == null ? "" : body;
        this.open = open;
    }

    public static Message parse(JSONObject o) {
        JSONObject action = Js.obj(o, "action");
        return new Message(Js.str(o, "id"), Js.str(o, "type"), Js.instant(o, "created_at"), Js.str(o, "title"),
                Js.str(o, "body"), action == null ? null : Js.str(action, "open"));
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
