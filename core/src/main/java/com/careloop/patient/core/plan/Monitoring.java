package com.careloop.patient.core.plan;

import com.careloop.patient.core.json.Js;

import org.json.JSONObject;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/** The monitoring window from the care plan. Both dates are inclusive local dates. */
public final class Monitoring {
    public static final int STATE_NOT_STARTED = 0;
    public static final int STATE_ACTIVE = 1;
    public static final int STATE_ENDED = 2;

    public final LocalDate startDate;
    public final LocalDate endDate;
    public final String status;   // "active" or another server status

    public Monitoring(LocalDate startDate, LocalDate endDate, String status) {
        if (startDate == null || endDate == null) throw new IllegalArgumentException("monitoring dates missing");
        if (endDate.isBefore(startDate)) throw new IllegalArgumentException("end_date before start_date");
        this.startDate = startDate;
        this.endDate = endDate;
        this.status = status == null ? "active" : status;
    }

    public static Monitoring parse(JSONObject o) {
        return new Monitoring(Js.date(o, "start_date"), Js.date(o, "end_date"), Js.str(o, "status"));
    }

    /** Number of monitored days, start and end included. */
    public int lengthDays() {
        return (int) ChronoUnit.DAYS.between(startDate, endDate) + 1;
    }

    /** 1-based. Day 1 is the start date. May be below 1 or above lengthDays. */
    public int dayNumber(LocalDate today) {
        return (int) ChronoUnit.DAYS.between(startDate, today) + 1;
    }

    public int daysLeft(LocalDate today) {
        return (int) Math.max(0L, ChronoUnit.DAYS.between(today, endDate));
    }

    public int state(LocalDate today) {
        if (!"active".equals(status) && !"pending".equals(status)) return STATE_ENDED;
        if (today.isBefore(startDate)) return STATE_NOT_STARTED;
        if (today.isAfter(endDate)) return STATE_ENDED;
        return STATE_ACTIVE;
    }
}
