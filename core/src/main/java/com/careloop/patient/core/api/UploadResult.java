package com.careloop.patient.core.api;

import com.careloop.patient.core.json.Js;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** The shared response of every upload call: how many were accepted, and why each rejected item was rejected. */
public final class UploadResult {
    public static final class Rejection {
        public final int index;
        public final String clientId;   // may be null on older servers
        public final String code;

        public Rejection(int index, String clientId, String code) {
            this.index = index;
            this.clientId = clientId;
            this.code = code;
        }
    }

    public final int accepted;
    public final List<Rejection> rejected;

    public UploadResult(int accepted, List<Rejection> rejected) {
        this.accepted = accepted;
        this.rejected = Collections.unmodifiableList(new ArrayList<>(rejected));
    }

    /**
     * Readings and predictions answer {accepted, rejected}. The Backend answers a batch of doses with {saved} and
     * one check-in response with the row it saved ({id, ...}); it rejects a whole call, never one item.
     */
    public static UploadResult parse(JSONObject o) {
        if (o.has("saved")) return new UploadResult(Js.integer(o, "saved", 0), Collections.<Rejection>emptyList());
        if (o.has("id")) return new UploadResult(1, Collections.<Rejection>emptyList());
        List<Rejection> rej = new ArrayList<>();
        JSONArray a = Js.arr(o, "rejected");
        for (int i = 0; i < a.length(); i++) {
            JSONObject r = a.optJSONObject(i);
            if (r == null) continue;
            String code = Js.str(r, "code");
            if (code == null) code = Js.str(r, "reason");
            rej.add(new Rejection(Js.integer(r, "index", -1), Js.str(r, "client_id"), code));
        }
        return new UploadResult(Js.integer(o, "accepted", 0), rej);
    }
}
