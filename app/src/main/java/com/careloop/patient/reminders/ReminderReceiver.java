package com.careloop.patient.reminders;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import com.careloop.patient.CareLoopApp;
import com.careloop.patient.Prefs;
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
        LocalStore store = LocalStore.get(app);
        if (Alarms.KIND_DOSE.equals(kind)) {
            LocalStore.DoseEntry e = store.dose(key);
            CarePlan plan = store.carePlan();
            if (e == null || !e.isPending() || plan == null) return;
            Medicine m = plan.prescription.medicine(e.dose.medicineId);
            if (m != null) Notifications.showDose(app, key, m);
        }
    }
}
