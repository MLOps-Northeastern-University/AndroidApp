package com.careloop.patient.reminders;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import com.careloop.patient.CareLoopApp;
import com.careloop.patient.Prefs;
import com.careloop.patient.core.plan.CarePlan;
import com.careloop.patient.data.LocalStore;
import com.careloop.patient.meds.Medicines;

/** Alarms do not survive a restart, and dose times follow the phone's time zone: set everything again. */
public final class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        String a = intent.getAction();
        if (!Intent.ACTION_BOOT_COMPLETED.equals(a) && !Intent.ACTION_TIME_CHANGED.equals(a)
                && !Intent.ACTION_TIMEZONE_CHANGED.equals(a)) return;
        Context app = context.getApplicationContext();
        Prefs p = Prefs.get(app);
        if (!p.isEnrolled() || p.isEnded() || !p.isOnboardingDone()) return;
        PendingResult pr = goAsync();
        CareLoopApp.io(() -> {
            try {
                CarePlan plan = LocalStore.get(app).carePlan();
                if (plan != null) Medicines.refresh(app, plan);
                Alarms.rescheduleAll(app);
            } finally {
                pr.finish();
            }
        });
    }
}
