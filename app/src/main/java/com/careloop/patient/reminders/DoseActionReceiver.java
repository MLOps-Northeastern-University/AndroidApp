package com.careloop.patient.reminders;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import androidx.core.app.NotificationManagerCompat;

import com.careloop.patient.Config;
import com.careloop.patient.CareLoopApp;
import com.careloop.patient.core.AdherenceRules;
import com.careloop.patient.core.ReminderPlan;
import com.careloop.patient.data.CarePlan;
import com.careloop.patient.data.RecoveryRepository;
import com.careloop.patient.sync.WorkScheduler;
import com.careloop.patient.widget.WidgetUpdater;

import java.time.LocalDate;

/** The "Taken" button on a medicine reminder: marks every due medicine in that slot as taken. */
public class DoseActionReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (!Config.ACTION_DOSE_TAKEN.equals(intent.getAction())) return;
        Context app = context.getApplicationContext();
        PendingResult pending = goAsync();
        String dateText = intent.getStringExtra("date");
        String slot = intent.getStringExtra("slot");
        CareLoopApp.io(() -> {
            try {
                if (dateText == null || slot == null) return;
                LocalDate date = LocalDate.parse(dateText);
                RecoveryRepository repo = RecoveryRepository.get(app);
                CarePlan plan = repo.getCarePlanSync();
                if (plan != null) {
                    for (ReminderPlan.Dose d : ReminderPlan.dosesFor(date, plan.medications)) {
                        if (!d.slot.equals(slot)) continue;
                        repo.setDoseStatusSync(date, slot, d.medIndex, plan.medications.get(d.medIndex).name,
                                AdherenceRules.TAKEN);
                    }
                }
                NotificationManagerCompat.from(app).cancel(Config.NOTIF_MEDS_BASE + ReminderPlan.SLOTS.indexOf(slot));
                WidgetUpdater.updateAll(app);
                WorkScheduler.enqueueUpload(app);
            } catch (RuntimeException e) {
                ReminderReceiver.warn("medicine action failed", e);
            } finally {
                pending.finish();
            }
        });
    }
}
