package com.careloop.patient.core.plan;

import com.careloop.patient.core.json.Js;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;

/**
 * Turns the Backend's answer to GET /v1/me/care-plan into the care plan the app keeps (the contract's shape, read
 * by {@link CarePlan#parse}). The Backend sends less, so some fields are derived here:
 *
 * <ul>
 *   <li>version: a number from the whole answer, so any change gives a new version. The Backend sends no ETag.</li>
 *   <li>prescription.version: a number from the medicines, which the dose ids use. The Backend gives each medicine
 *       a new id when the prescription changes, so a new list always gives a new version.</li>
 *   <li>monitoring: from the day of enrolled_at in the phone's zone, for monitoring_days days. Status is active:
 *       the Backend answers 403 when monitoring has ended.</li>
 *   <li>patient: the first word of patient_name as the first name. No phone or email.</li>
 *   <li>care_team: the first entry of the Backend's care_team list, or none while the list is empty.</li>
 *   <li>prescription.updated_at and prescribed_by: from the medicine updated last, when the Backend sends them.</li>
 *   <li>settings: the Backend's (check-in time, sync interval, and settings.watch for Parkinson's) when it sends
 *       them; otherwise none, so the pack's check-in time and a 60-minute sync apply.</li>
 * </ul>
 *
 * Medicine fields the Backend may add later (start_date, end_date, instructions) are read when present.
 */
public final class BackendPlan {
    private BackendPlan() {}

    /** True for the Backend's shape: it names the patient in one string. */
    public static boolean isBackendShape(JSONObject o) {
        return o != null && o.has("patient_name");
    }

    public static JSONObject toAppShape(JSONObject b, ZoneId zone, Instant now) throws JSONException {
        JSONObject o = new JSONObject();
        o.put("version", Js.contentVersion(b));

        String name = Js.str(b, "patient_name");
        String first = name == null ? "" : name.trim().split("\\s+")[0];
        o.put("patient", new JSONObject().put("first_name", first).put("preferred_name", JSONObject.NULL)
                .put("phone", JSONObject.NULL).put("email", JSONObject.NULL));

        Instant enrolled = instant(Js.str(b, "enrolled_at"));
        LocalDate start = (enrolled == null ? now : enrolled).atZone(zone).toLocalDate();
        int days = Math.max(1, Js.integer(b, "monitoring_days", 1));
        o.put("monitoring", new JSONObject().put("start_date", start.toString())
                .put("end_date", start.plusDays(days - 1L).toString()).put("status", "active"));

        JSONArray team = Js.arr(b, "care_team");
        JSONObject firstTeam = team.length() > 0 ? team.optJSONObject(0) : null;
        if (firstTeam != null) o.put("care_team", firstTeam);

        JSONArray packs = Js.arr(b, "packs");
        JSONArray conditions = new JSONArray();
        for (int i = 0; i < packs.length(); i++) {
            JSONObject p = packs.getJSONObject(i);
            conditions.put(new JSONObject().put("pack_id", Js.str(p, "id")).put("pack_version", Js.integer(p, "version", 1)));
        }
        o.put("conditions", conditions);
        o.put("packs", packs);

        JSONArray rx = Js.arr(b, "prescriptions");
        JSONArray medicines = new JSONArray();
        Instant updatedAt = null;
        String prescribedBy = null;
        for (int i = 0; i < rx.length(); i++) {
            JSONObject m = rx.getJSONObject(i);
            Instant updated = instant(Js.str(m, "updated_at"));
            if (updated != null && (updatedAt == null || updated.isAfter(updatedAt))) {
                updatedAt = updated;
                prescribedBy = Js.str(m, "prescribed_by");
            }
            if (prescribedBy == null) prescribedBy = Js.str(m, "prescribed_by");
            JSONArray times = Js.arr(m, "times");
            JSONObject med = new JSONObject().put("medicine_id", Js.str(m, "id")).put("name", Js.str(m, "name"))
                    .put("dose", Js.str(m, "dose")).put("times_per_day", times.length()).put("times", times);
            for (String extra : new String[] {"start_date", "end_date", "instructions"}) {
                Js.putNullable(med, extra, Js.str(m, extra));
            }
            medicines.put(med);
        }
        JSONObject prescription = new JSONObject().put("version", Js.contentVersion(rx));
        Js.putNullable(prescription, "updated_at", updatedAt == null ? null : Js.iso(updatedAt));
        Js.putNullable(prescription, "prescribed_by", prescribedBy);
        o.put("prescription", prescription.put("medicines", medicines));

        o.put("appointments", Js.arr(b, "appointments"));
        JSONObject sent = Js.obj(b, "settings");
        JSONObject settings = new JSONObject().put("checkin_time", JSONObject.NULL).put("sync_interval_minutes", 60);
        if (sent != null) {
            Js.putNullable(settings, "checkin_time", Js.str(sent, "checkin_time"));
            settings.put("sync_interval_minutes", Js.integer(sent, "sync_interval_minutes", 60));
            JSONObject watch = Js.obj(sent, "watch");
            if (watch != null) settings.put("watch", watch);
        }
        o.put("settings", settings);
        return o;
    }

    /** ISO 8601 with an offset or "Z", or without one (then UTC, as a database without zones would give it). */
    static Instant instant(String s) {
        if (s == null || s.isEmpty()) return null;
        try {
            return Js.instant(s);
        } catch (DateTimeParseException e) {
            return LocalDateTime.parse(s).toInstant(ZoneOffset.UTC);
        }
    }
}
