package com.careloop.patient.core.plan;

import com.careloop.patient.core.json.Js;

import org.json.JSONObject;

import java.time.LocalTime;

/** The care plan's settings block: the default check-in time and the sync interval. */
public final class PlanSettings {
    public static final int MIN_SYNC_MINUTES = 15;   // WorkManager's shortest periodic interval

    public final LocalTime checkinTime;   // may be null (then the pack's "ask" time is used)
    public final int syncIntervalMinutes;

    public PlanSettings(LocalTime checkinTime, int syncIntervalMinutes) {
        this.checkinTime = checkinTime;
        this.syncIntervalMinutes = Math.max(MIN_SYNC_MINUTES, syncIntervalMinutes);
    }

    public static PlanSettings parse(JSONObject o) {
        if (o == null) return new PlanSettings(null, 60);
        return new PlanSettings(Js.time(Js.str(o, "checkin_time")), Js.integer(o, "sync_interval_minutes", 60));
    }
}
