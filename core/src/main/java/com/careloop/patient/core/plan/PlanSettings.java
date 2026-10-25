package com.careloop.patient.core.plan;

import com.careloop.patient.core.json.Js;
import com.careloop.patient.core.watch.WatchConfig;

import org.json.JSONObject;

import java.time.LocalTime;

/** The care plan's settings block: the default check-in time, the sync interval, and how the watch records. */
public final class PlanSettings {
    public static final int MIN_SYNC_MINUTES = 15;   // WorkManager's shortest periodic interval

    public final LocalTime checkinTime;   // may be null (then the pack's "ask" time is used)
    public final int syncIntervalMinutes;
    public final WatchConfig watch;       // settings.watch, or the defaults

    public PlanSettings(LocalTime checkinTime, int syncIntervalMinutes) {
        this(checkinTime, syncIntervalMinutes, WatchConfig.DEFAULT);
    }

    public PlanSettings(LocalTime checkinTime, int syncIntervalMinutes, WatchConfig watch) {
        this.checkinTime = checkinTime;
        this.syncIntervalMinutes = Math.max(MIN_SYNC_MINUTES, syncIntervalMinutes);
        this.watch = watch == null ? WatchConfig.DEFAULT : watch;
    }

    public static PlanSettings parse(JSONObject o) {
        if (o == null) return new PlanSettings(null, 60);
        return new PlanSettings(Js.time(Js.str(o, "checkin_time")), Js.integer(o, "sync_interval_minutes", 60),
                WatchConfig.parse(Js.obj(o, "watch")));
    }
}
