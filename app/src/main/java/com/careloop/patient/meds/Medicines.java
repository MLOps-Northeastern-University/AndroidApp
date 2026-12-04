package com.careloop.patient.meds;

import android.content.Context;
import android.util.Log;

import com.careloop.patient.CareLoopApp;
import com.careloop.patient.Config;
import com.careloop.patient.Prefs;
import com.careloop.patient.core.dose.Dose;
import com.careloop.patient.core.dose.DoseSchedule;
import com.careloop.patient.core.plan.CarePlan;
import com.careloop.patient.core.sync.Outbox;
import com.careloop.patient.data.LocalStore;
import com.careloop.patient.notify.Notifications;
import com.careloop.patient.reminders.Alarms;
import com.careloop.patient.sync.WorkScheduler;

import com.careloop.patient.core.json.Js;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The dose schedule on the phone: built from the prescription for the next 7 days, marked Taken or Skip by the
 * patient, and marked missed 3 hours after a dose time. Every mark goes to the outbox first. Blocking.
 */
public final class Medicines {
    private Medicines() {}

    /** Rebuilds the next 7 days from the prescription and sets the dose alarms again. */
    public static void refresh(Context app, CarePlan plan) {
        LocalStore store = LocalStore.get(app);
        ZoneId zone = ZoneId.systemDefault();
        LocalDate today = LocalDate.now(zone);
        store.replaceSchedule(DoseSchedule.build(plan.prescription, today, today.plusDays(DoseSchedule.DAYS_AHEAD), zone),
                Instant.now());
        Alarms.rescheduleDoses(app);
        Alarms.reschedulePrompts(app);   // they keep away from the dose times
    }

    /** Taken (now) or Skip. */
    public static void mark(Context ctx, String clientId, String status) { mark(ctx, clientId, status, Instant.now()); }

    /**
     * Taken at takenAt (when the patient says they took it: they may log it later) or Skip. The same dose can be
     * changed later; its client_id stays the same and the Backend keeps the latest.
     */
    public static void mark(Context ctx, String clientId, String status, Instant takenAt) {
        Context app = ctx.getApplicationContext();
        LocalStore store = LocalStore.get(app);
        LocalStore.DoseEntry e = store.dose(clientId);
        if (e == null) return;
        Instant now = Instant.now();
        Instant taken = takenAt.isAfter(now) ? now : takenAt;
        try {
            store.enqueue(Outbox.DOSE, clientId, e.dose.toJson(status, now, taken));
        } catch (JSONException ex) {
            return;
        }
        store.setDoseStatus(clientId, status, now, taken);
        afterChange(app, clientId);
    }

    /** Takes back a Taken or a Skip: the dose is not marked again, and the Backend forgets it. */
    public static void undo(Context ctx, String clientId) {
        Context app = ctx.getApplicationContext();
        LocalStore store = LocalStore.get(app);
        LocalStore.DoseEntry e = store.dose(clientId);
        if (e == null || e.isPending()) return;
        try {
            store.enqueue(Outbox.DOSE, clientId, e.dose.toJson(Dose.UNDONE, Instant.now()));
        } catch (JSONException ex) {
            return;
        }
        store.setDoseStatus(clientId, Dose.PENDING, null);
        afterChange(app, clientId);
    }

    // ---- Extra doses: taken outside the schedule, such as an extra levodopa during an OFF ----

    private static final String EXTRA_STATE = "extra_doses";
    private static final Duration EXTRA_KEEP = Duration.ofDays(8);   // the week's history, and a day more

    /** One extra dose: which medicine, when it was taken, and its client_id (also its outbox item's). */
    public static final class Extra {
        public final String clientId;
        public final String medicineId;
        public final Instant takenAt;
        Extra(String clientId, String medicineId, Instant takenAt) {
            this.clientId = clientId;
            this.medicineId = medicineId;
            this.takenAt = takenAt;
        }
    }

    /**
     * Logs a dose outside the schedule. It is sent as a taken dose with no scheduled_for, so the model and the
     * care team's timeline see it at its time, and kept on the phone (sealed) for the week's history. Returns its
     * client_id, or null when it could not be saved.
     */
    public static synchronized String logExtra(Context ctx, String medicineId, Instant takenAt) {
        Context app = ctx.getApplicationContext();
        LocalStore store = LocalStore.get(app);
        Instant now = Instant.now();
        Instant taken = takenAt.isAfter(now) ? now : takenAt;
        String clientId = "extra:" + UUID.randomUUID();
        try {
            store.enqueue(Outbox.DOSE, clientId, new JSONObject()
                    .put("medicine_id", medicineId)
                    .put("client_id", clientId)
                    .put("status", Dose.TAKEN)
                    .put("taken_at", Js.iso(taken))
                    .put("recorded_at", Js.iso(now)));
            JSONArray kept = new JSONArray();
            for (Extra e : extras(store, now.minus(EXTRA_KEEP), now.plus(Duration.ofDays(1)))) kept.put(json(e));
            kept.put(json(new Extra(clientId, medicineId, taken)));
            store.setSealedState(EXTRA_STATE, new JSONObject().put("doses", kept));
        } catch (JSONException ex) {
            return null;
        }
        WorkScheduler.syncNow(app, WorkScheduler.REASON_ACTION, false, false);
        CareLoopApp.notifyChanged();
        return clientId;
    }

    /** Extra doses taken from {@code from} until {@code to}, oldest first. */
    public static List<Extra> extras(LocalStore store, Instant from, Instant to) {
        List<Extra> out = new ArrayList<>();
        JSONObject all = store.sealedState(EXTRA_STATE);
        JSONArray doses = all == null ? null : all.optJSONArray("doses");
        if (doses == null) return out;
        for (int i = 0; i < doses.length(); i++) {
            JSONObject o = doses.optJSONObject(i);
            Instant at = o == null ? null : Js.instant(o, "taken_at");
            if (at == null || at.isBefore(from) || !at.isBefore(to)) continue;
            out.add(new Extra(Js.str(o, "client_id"), Js.str(o, "medicine_id"), at));
        }
        out.sort((a, b) -> a.takenAt.compareTo(b.takenAt));
        return out;
    }

    private static JSONObject json(Extra e) throws JSONException {
        return new JSONObject().put("client_id", e.clientId).put("medicine_id", e.medicineId).put("taken_at", Js.iso(e.takenAt));
    }

    private static void afterChange(Context app, String clientId) {
        Notifications.cancelDose(app, clientId);
        Alarms.rescheduleDoses(app);
        WorkScheduler.syncNow(app, WorkScheduler.REASON_ACTION, false, false);
        CareLoopApp.notifyChanged();
    }

    /** Doses still unmarked 3 hours after their time (or after a reminder moved later) are marked missed, on the phone only. */
    public static int markMissed(Context ctx, LocalStore store, Instant now) {
        Prefs prefs = Prefs.get(ctx.getApplicationContext());
        ZoneId zone = ZoneId.systemDefault();
        int n = 0;
        for (LocalStore.DoseEntry e : store.doses(now.minus(Duration.ofDays(7)), now)) {
            if (!e.isPending()) continue;
            Instant reminder = e.dose.reminderAt(prefs.reminderTime(e.dose.medicineId, e.dose.time), zone);
            if (!e.dose.isMissedAt(now, reminder)) continue;
            // Phone only: a missed dose is the absence of one, so nothing is sent (and an Undo still queued for this
            // dose is not replaced by it in the outbox).
            store.setDoseStatus(e.dose.clientId(), Dose.MISSED, now);
            n++;
        }
        if (n > 0) Log.i(Config.TAG, "doses marked missed: " + n);
        return n;
    }
}
