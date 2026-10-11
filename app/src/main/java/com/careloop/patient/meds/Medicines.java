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

    /** Taken or Skip. The same dose can be changed later; its client_id stays the same and the API keeps the latest. */
    public static void mark(Context ctx, String clientId, String status) {
        Context app = ctx.getApplicationContext();
        LocalStore store = LocalStore.get(app);
        LocalStore.DoseEntry e = store.dose(clientId);
        if (e == null) return;
        Instant now = Instant.now();
        try {
            store.enqueue(Outbox.DOSE, clientId, e.dose.toJson(status, now));
        } catch (JSONException ex) {
            return;
        }
        store.setDoseStatus(clientId, status, now);
        Notifications.cancel(app, Notifications.doseId(clientId));
        Alarms.rescheduleDoses(app);
        WorkScheduler.syncNow(app, WorkScheduler.REASON_ACTION, false, false);
        CareLoopApp.notifyChanged();
    }

    /** Doses still unmarked 3 hours after their time (or after a reminder moved later) are sent as missed. */
    public static int markMissed(Context ctx, LocalStore store, Instant now) {
        Prefs prefs = Prefs.get(ctx.getApplicationContext());
        ZoneId zone = ZoneId.systemDefault();
        int n = 0;
        for (LocalStore.DoseEntry e : store.doses(now.minus(Duration.ofDays(7)), now)) {
            if (!e.isPending()) continue;
            Instant reminder = e.dose.reminderAt(prefs.reminderTime(e.dose.medicineId, e.dose.time), zone);
            if (!e.dose.isMissedAt(now, reminder)) continue;
            try {
                store.enqueue(Outbox.DOSE, e.dose.clientId(), e.dose.toJson(Dose.MISSED, now));
                store.setDoseStatus(e.dose.clientId(), Dose.MISSED, now);
                n++;
            } catch (JSONException ignored) {
                // Not sendable; leave it pending.
            }
        }
        if (n > 0) Log.i(Config.TAG, "doses marked missed: " + n);
        return n;
    }
}
