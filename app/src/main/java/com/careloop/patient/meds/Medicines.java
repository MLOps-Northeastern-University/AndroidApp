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

import org.json.JSONException;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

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
