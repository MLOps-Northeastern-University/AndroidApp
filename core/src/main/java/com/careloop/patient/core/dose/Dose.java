package com.careloop.patient.core.dose;

import com.careloop.patient.core.json.Js;

import org.json.JSONException;
import org.json.JSONObject;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Locale;

/**
 * One scheduled dose: a medicine at one prescribed time on one date. Its client id is built from the
 * schedule (dose:{prescription_version}:{medicine_id}:{date}:{time}), so it stays the same when the
 * patient changes Taken to Skip, and the server keeps the latest status.
 */
public final class Dose {
    public static final String PENDING = "pending";   // phone-only: not marked yet
    public static final String TAKEN = "taken";
    public static final String SKIPPED = "skipped";
    public static final String MISSED = "missed";
    public static final String UNDONE = "undone";     // sent only: the patient took back a Taken or a Skip

    /** A dose still unmarked this long after its time is reported as missed. */
    public static final long MISSED_AFTER_HOURS = 3;
    public static final int MAX_PER_CALL = 200;

    public final int prescriptionVersion;
    public final String medicineId;
    public final LocalDate date;
    public final LocalTime time;          // the prescribed time (the slot), never the patient's reminder time
    public final Instant scheduledFor;    // date + time in the patient's zone, as UTC

    public Dose(int prescriptionVersion, String medicineId, LocalDate date, LocalTime time, Instant scheduledFor) {
        this.prescriptionVersion = prescriptionVersion;
        this.medicineId = medicineId;
        this.date = date;
        this.time = time;
        this.scheduledFor = scheduledFor;
    }

    public String clientId() {
        return clientId(prescriptionVersion, medicineId, date, time);
    }

    public static String clientId(int prescriptionVersion, String medicineId, LocalDate date, LocalTime time) {
        return String.format(Locale.ROOT, "dose:%d:%s:%s:%s", prescriptionVersion, medicineId, date, Js.hhmm(time));
    }

    /** True when the dose is still unmarked 3 hours after its time. */
    public boolean isMissedAt(Instant now) {
        return isMissedAt(now, null);
    }

    /**
     * True when the dose is still unmarked 3 hours after its time: the slot, or the patient's reminder when they
     * moved it later, so a dose is never missed before its reminder rings.
     */
    public boolean isMissedAt(Instant now, Instant reminder) {
        Instant from = reminder != null && reminder.isAfter(scheduledFor) ? reminder : scheduledFor;
        return !now.isBefore(from.plusSeconds(MISSED_AFTER_HOURS * 3600));
    }

    /**
     * When the reminder rings: the patient's reminder time on the dose's date, or on the day before or after when
     * that is nearer the slot, so a 22:00 dose moved to 00:15 rings that night, not 22 hours early.
     */
    public Instant reminderAt(LocalTime reminder, ZoneId zone) {
        LocalDateTime slot = date.atTime(time);
        LocalDateTime at = date.atTime(reminder);
        if (Duration.between(slot, at).toMinutes() > 12 * 60) at = at.minusDays(1);
        else if (Duration.between(at, slot).toMinutes() > 12 * 60) at = at.plusDays(1);
        return at.atZone(zone).toInstant();
    }

    /** As {@link #toJson(String, Instant, Instant)}, taken when it was recorded. */
    public JSONObject toJson(String status, Instant recordedAt) throws JSONException {
        return toJson(status, recordedAt, recordedAt);
    }

    /**
     * One item of POST /v1/me/doses (endpoint 7). The Backend reads medicine_id, status, taken_at, and
     * scheduled_for, and keeps one dose per client_id: sent again, it replaces the first (a corrected time, skipped
     * then taken), and UNDONE removes it. Missed doses stay on the phone ({@link com.careloop.patient.core.api.Uploads}).
     * takenAt is when the patient says they took it, which can be earlier than when they logged it (recordedAt).
     */
    public JSONObject toJson(String status, Instant recordedAt, Instant takenAt) throws JSONException {
        if (!TAKEN.equals(status) && !SKIPPED.equals(status) && !MISSED.equals(status) && !UNDONE.equals(status)) {
            throw new IllegalArgumentException("status must be taken, skipped, missed, or undone");
        }
        JSONObject o = new JSONObject();
        o.put("medicine_id", medicineId);
        if (TAKEN.equals(status)) o.put("taken_at", Js.iso(takenAt));
        o.put("client_id", clientId());
        o.put("prescription_version", prescriptionVersion);
        o.put("scheduled_for", Js.iso(scheduledFor));
        o.put("status", status);
        o.put("recorded_at", Js.iso(recordedAt));
        return o;
    }
}
