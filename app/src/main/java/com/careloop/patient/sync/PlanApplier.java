package com.careloop.patient.sync;

import android.content.Context;

import com.careloop.patient.Prefs;
import com.careloop.patient.core.plan.Appointment;
import com.careloop.patient.core.plan.CarePlan;
import com.careloop.patient.core.plan.PlanSettings;
import com.careloop.patient.data.LocalStore;
import com.careloop.patient.meds.Medicines;
import com.careloop.patient.notify.Notifications;
import com.careloop.patient.reminders.Alarms;

import java.util.HashSet;
import java.util.Set;

/** Applies a new care plan on the phone: the window, the sync interval, and everything set from the plan. */
public final class PlanApplier {
    private PlanApplier() {}

    /** {@code before} is null right after enroll. */
    public static void apply(Context ctx, CarePlan before, CarePlan after) {
        Prefs p = Prefs.get(ctx);
        p.setWindow(after.monitoring.startDate, after.monitoring.endDate);
        int minutes = Math.max(PlanSettings.MIN_SYNC_MINUTES, after.settings.syncIntervalMinutes);
        if (minutes != p.syncIntervalMinutes()) {
            p.setSyncIntervalMinutes(minutes);
            if (before != null) WorkScheduler.ensurePeriodic(ctx);
        }
        LocalStore store = LocalStore.get(ctx);
        if (before == null) store.markPrescriptionSeen();
        Medicines.refresh(ctx, after);
        Alarms.rescheduleAll(ctx);
        if (before != null && before.prescription.version != after.prescription.version && store.medicinesChanged()) {
            Notifications.showMedicinesChanged(ctx);
        }
        if (before != null && !appointmentKeys(before).equals(appointmentKeys(after))) {
            Notifications.showAppointmentsChanged(ctx);
        }
    }

    /** What the patient would notice: which appointments, when, and whether they are cancelled. */
    static Set<String> appointmentKeys(CarePlan plan) {
        Set<String> out = new HashSet<>();
        for (Appointment a : plan.appointments) out.add(a.id + "|" + a.start + "|" + a.isCancelled() + "|" + a.location + "|" + a.videoUrl);
        return out;
    }
}
