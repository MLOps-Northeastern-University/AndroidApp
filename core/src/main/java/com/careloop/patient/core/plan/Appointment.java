package com.careloop.patient.core.plan;

import com.careloop.patient.core.json.Js;

import org.json.JSONObject;

import java.time.Instant;

public final class Appointment {
    public final String id;
    public final Instant start;
    public final Instant end;
    public final String type;       // "video" or "in_person" (any other value is shown as in person)
    public final String with;
    public final String location;   // may be null
    public final String videoUrl;   // may be null
    public final String status;     // "confirmed", "requested", "cancelled", ...

    public Appointment(String id, Instant start, Instant end, String type, String with, String location,
                       String videoUrl, String status) {
        this.id = id;
        this.start = start;
        this.end = end;
        this.type = type == null ? "in_person" : type;
        this.with = with == null ? "" : with;
        this.location = location;
        this.videoUrl = videoUrl;
        this.status = status == null ? "confirmed" : status;
    }

    public static Appointment parse(JSONObject o) {
        return new Appointment(Js.str(o, "id"), Js.instant(o, "start"), Js.instant(o, "end"), Js.str(o, "type"),
                Js.str(o, "with"), Js.str(o, "location"), Js.str(o, "video_url"), Js.str(o, "status"));
    }

    public boolean isVideo() { return "video".equals(type) && videoUrl != null && !videoUrl.isEmpty(); }

    public boolean isCancelled() { return "cancelled".equals(status) || "canceled".equals(status); }
}
