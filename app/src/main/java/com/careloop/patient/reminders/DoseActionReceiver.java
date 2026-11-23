package com.careloop.patient.reminders;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import com.careloop.patient.CareLoopApp;
import com.careloop.patient.checkin.QuickCheckIns;
import com.careloop.patient.Prefs;
import com.careloop.patient.core.dose.Dose;
import com.careloop.patient.meds.Medicines;
import com.careloop.patient.notify.Notifications;

/** Taken or Skip pressed on a medicine reminder. */
public final class DoseActionReceiver extends BroadcastReceiver {
    public static final String ACTION_TAKEN = "com.careloop.patient.DOSE_TAKEN";
    public static final String ACTION_SKIPPED = "com.careloop.patient.DOSE_SKIPPED";
    public static final String ACTION_SNOOZE = "com.careloop.patient.DOSE_SNOOZE";
    public static final String EXTRA_CLIENT_ID = "client_id";

    @Override
    public void onReceive(Context context, Intent intent) {
        // A notification can outlive the enrollment (an old one tapped after Stop sharing): do nothing, so the
        // deleted database is not opened again.
        Prefs p = Prefs.get(context);
        if (!p.isEnrolled() || p.isEnded()) return;
        String clientId = intent.getStringExtra(EXTRA_CLIENT_ID);
        if (clientId != null && ACTION_SNOOZE.equals(intent.getAction())) {
            Context app = context.getApplicationContext();
            Alarms.snooze(app, clientId);
            Notifications.cancelDose(app, clientId);
            return;
        }
        String status = ACTION_TAKEN.equals(intent.getAction()) ? Dose.TAKEN
                : ACTION_SKIPPED.equals(intent.getAction()) ? Dose.SKIPPED : null;
        if (clientId == null || status == null) return;
        Context app = context.getApplicationContext();
        PendingResult pr = goAsync();
        CareLoopApp.io(() -> {
            try {
                Medicines.mark(app, clientId, status);
                if (Dose.TAKEN.equals(status)) QuickCheckIns.askAfterDose(app);   // "Dose noted. How has your movement been?"
            } finally {
                pr.finish();
            }
        });
    }
}
