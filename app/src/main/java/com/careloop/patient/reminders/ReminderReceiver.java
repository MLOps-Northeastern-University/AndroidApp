package com.careloop.patient.reminders;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

import com.careloop.patient.Config;
import com.careloop.patient.CareLoopApp;
import com.careloop.patient.core.AdherenceRules;
import com.careloop.patient.core.ReminderPlan;
import com.careloop.patient.data.CarePlan;
import com.careloop.patient.data.RecoveryRepository;
import com.careloop.patient.notify.Notifications;
import com.careloop.patient.privacy.WindowGuard;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** Fires a medicine or visit reminder, then rolls the schedule forward. */
public class ReminderReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        Context app = context.getApplicationContext();
        PendingResult pending = goAsync();
        String action = intent.getAction();
        CareLoopApp.io(() -> {
            try {
                if (Config.ACTION_DOSE_REMINDER.equals(action)) {
                    remindDoses(app, intent);
                } else if (Config.ACTION_VISIT_REMINDER.equals(action)) {
                    remindVisit(app, intent);
                }
                ReminderScheduler.scheduleNext48h(app);
            } catch (RuntimeException e) {
                Log.w(Config.TAG, "reminder failed: " + e.getClass().getSimpleName());
            } finally {
                pending.finish();
            }
        });
    }

    private static void remindDoses(Context app, Intent intent) {
        LocalDate date = LocalDate.parse(intent.getStringExtra("date"));
        String slot = intent.getStringExtra("slot");
        if (!WindowGuard.isActive(app, date)) return;
        RecoveryRepository repo = RecoveryRepository.get(app);
        CarePlan plan = repo.getCarePlanSync();
        if (plan == null) return;
        List<AdherenceRules.DoseRecord> records = repo.getDoseRecordsSync(date, date);
        List<String> names = new ArrayList<>();
        for (ReminderPlan.Dose d : ReminderPlan.dosesFor(date, plan.medications)) {
            if (!d.slot.equals(slot) || isTaken(records, date, d)) continue;
            names.add(plan.medications.get(d.medIndex).name);
        }
        if (!names.isEmpty()) Notifications.showDoseReminder(app, slot, date, names);
    }

    private static void remindVisit(Context app, Intent intent) {
        int index = intent.getIntExtra("index", -1);
        boolean dayBefore = intent.getBooleanExtra("dayBefore", false);
        CarePlan plan = RecoveryRepository.get(app).getCarePlanSync();
        if (plan == null || index < 0 || index >= plan.appointments.size()) return;
        Notifications.showVisitReminder(app, index, plan.appointments.get(index), dayBefore);
    }

    /** Logs the failure type only (never values). Shared by the receivers in this package. */
    static void warn(String what, RuntimeException e) {
        Log.w(Config.TAG, what + ": " + e.getClass().getSimpleName());
    }

    static boolean isTaken(List<AdherenceRules.DoseRecord> records, LocalDate date, ReminderPlan.Dose d) {
        for (AdherenceRules.DoseRecord r : records) {
            if (r.date.equals(date) && r.slot.equals(d.slot) && r.medIndex == d.medIndex
                    && r.status == AdherenceRules.TAKEN) {
                return true;
            }
        }
        return false;
    }
}
