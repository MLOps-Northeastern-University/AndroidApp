package com.careloop.patient.reminders;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import com.careloop.patient.CareLoopApp;
import com.careloop.patient.Prefs;
import com.careloop.patient.checkin.CheckIns;
import com.careloop.patient.checkin.QuickCheckIns;
import com.careloop.patient.core.pack.CheckInResponse;
import com.careloop.patient.core.plan.Appointment;
import com.careloop.patient.core.plan.CarePlan;
import com.careloop.patient.core.plan.Medicine;
import com.careloop.patient.data.LocalStore;
import com.careloop.patient.notify.Notifications;

import java.util.List;

/** An alarm went off. Shows the reminder if it still applies. */
public final class ReminderReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        Uri uri = intent.getData();
        if (uri == null) return;
        List<String> parts = uri.getPathSegments();
        if (parts.size() < 2) return;
        Context app = context.getApplicationContext();
        PendingResult pr = goAsync();
        CareLoopApp.io(() -> {
            try {
                Prefs p = Prefs.get(app);
                if (p.isEnrolled() && !p.isEnded()) handle(app, parts.get(0), parts.get(1));
            } finally {
                pr.finish();
            }
        });
    }

    private static void handle(Context app, String kind, String key) {
        Alarms.fired(app, kind, key);
        LocalStore store = LocalStore.get(app);
        if (Alarms.KIND_DOSE.equals(kind) || Alarms.KIND_SNOOZE.equals(kind)) {
            LocalStore.DoseEntry e = store.dose(key);
            CarePlan plan = store.carePlan();
            if (e == null || !e.isPending() || plan == null) return;
            Medicine m = plan.prescription.medicine(e.dose.medicineId);
            if (m != null) Notifications.showDose(app, key, m);
        } else if (Alarms.KIND_CHECKIN.equals(kind)) {
            if (!CheckIns.doneToday(app)) {
                Prefs p = Prefs.get(app);
                if (p.pendingCheckInTrigger() == null) p.setPendingCheckInTrigger(CheckInResponse.TRIGGER_DAILY);
                Notifications.showCheckIn(app, CheckInResponse.TRIGGER_CARE_TEAM.equals(p.pendingCheckInTrigger()));
            }
            Alarms.rescheduleCheckIn(app);
        } else if (Alarms.KIND_PROMPT.equals(kind)) {
            QuickCheckIns.prompt(app);
            Alarms.reschedulePrompts(app);
        } else if (Alarms.KIND_APPOINTMENT.equals(kind)) {
            int cut = key.lastIndexOf('_');
            if (cut <= 0) return;
            String id = key.substring(0, cut);
            CarePlan plan = store.carePlan();
            if (plan == null) return;
            for (Appointment a : plan.appointments) {
                if (id.equals(a.id) && !a.isCancelled()) {
                    Notifications.showAppointment(app, a, plan.careTeam.doctor, Alarms.DAY_BEFORE.equals(key.substring(cut + 1)));
                }
            }
        }
    }
}
