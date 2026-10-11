package com.careloop.patient.core.pack;

import com.careloop.patient.core.json.Js;

import org.json.JSONObject;

/** A plain-words message from the pack that the app shows the patient, for example after a model run. */
public final class Nudge {
    public final String title;
    public final String body;

    public Nudge(String title, String body) {
        this.title = title == null ? "" : title;
        this.body = body == null ? "" : body;
    }

    public static Nudge parse(JSONObject o) {
        return new Nudge(Js.str(o, "title"), Js.str(o, "body"));
    }
}
