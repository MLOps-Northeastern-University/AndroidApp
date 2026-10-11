package com.careloop.patient.core.dose;

import com.careloop.patient.core.json.Js;

import org.json.JSONException;
import org.json.JSONObject;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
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
        return !now.isBefore(scheduledFor.plusSeconds(MISSED_AFTER_HOURS * 3600));
    }

    /** One item of POST /v1/me/doses (endpoint 7). */
    public JSONObject toJson(String status, Instant recordedAt) throws JSONException {
        if (!TAKEN.equals(status) && !SKIPPED.equals(status) && !MISSED.equals(status)) {
            throw new IllegalArgumentException("status must be taken, skipped, or missed");
        }
        JSONObject o = new JSONObject();
        o.put("client_id", clientId());
        o.put("prescription_version", prescriptionVersion);
        o.put("medicine_id", medicineId);
        o.put("scheduled_for", Js.iso(scheduledFor));
        o.put("status", status);
        o.put("recorded_at", Js.iso(recordedAt));
        return o;
    }
}
