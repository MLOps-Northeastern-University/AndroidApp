package com.careloop.patient.reminders;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

import com.careloop.patient.Config;
import com.careloop.patient.Prefs;
import com.careloop.patient.core.RecoveryWindow;
import com.careloop.patient.core.ReminderPlan;
import com.careloop.patient.crypto.VaultShreddedException;
import com.careloop.patient.data.CarePlan;
import com.careloop.patient.data.RecoveryRepository;
import com.careloop.patient.privacy.WindowGuard;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/** Inexact medicine and visit reminders for the next 48 hours. Both public methods run off the main thread. */
public final class ReminderScheduler {
    private ReminderScheduler() {}

    public static void scheduleNext48h(Context ctx) {
        Context app = ctx.getApplicationContext();
        AlarmManager am = app.getSystemService(AlarmManager.class);
        cancelAll(app);
        Prefs prefs = Prefs.get(app);
        if (!prefs.hasEnrollment() || prefs.isShredDone() || !prefs.isOnboardingDone()) return;
        RecoveryWindow w = WindowGuard.window(app);
        CarePlan plan;
        try { plan = RecoveryRepository.get(app).getCarePlanSync(); } catch (VaultShreddedException e) { return; }
        if (plan == null) return;
        ZoneId zone = ZoneId.systemDefault();
        LocalDate today = LocalDate.now(zone);
        long nowMs = System.currentTimeMillis();
        Map<String, LocalTime> times = prefs.getSlotTimes();
        for (int dayOffset = 0; dayOffset <= 1; dayOffset++) {
            LocalDate d = today.plusDays(dayOffset);
            if (w.state(d) != RecoveryWindow.STATE_ACTIVE) continue;
            Set<String> slots = new LinkedHashSet<>();
            for (ReminderPlan.Dose dose : ReminderPlan.dosesFor(d, plan.medications)) slots.add(dose.slot);
            for (String slot : slots) {
                long at = d.atTime(times.get(slot)).atZone(zone).toInstant().toEpochMilli();
                if (at <= nowMs) continue;
                int rc = Config.ALARM_DOSE_BASE + dayOffset * 10 + ReminderPlan.SLOTS.indexOf(slot);
                Intent i = new Intent(app, ReminderReceiver.class).setAction(Config.ACTION_DOSE_REMINDER)
                        .putExtra("date", d.toString()).putExtra("slot", slot);
                am.setWindow(AlarmManager.RTC_WAKEUP, at, Config.REMINDER_WINDOW_MS, pending(app, rc, i));
            }
        }
        for (int k = 0; k < plan.appointments.size() && k < Config.MAX_APPOINTMENT_ALARMS; k++) {
            ZonedDateTime start = plan.appointments.get(k).start;
            long[] ats = {
                start.toLocalDate().minusDays(1).atTime(18, 0).atZone(zone).toInstant().toEpochMilli(),
                start.minusHours(2).toInstant().toEpochMilli()
            };
            for (int j = 0; j < 2; j++) {
                if (ats[j] <= nowMs || ats[j] > nowMs + 48L * 3600_000L) continue;
                Intent i = new Intent(app, ReminderReceiver.class).setAction(Config.ACTION_VISIT_REMINDER)
                        .putExtra("index", k).putExtra("dayBefore", j == 0);
                am.setWindow(AlarmManager.RTC_WAKEUP, ats[j], Config.REMINDER_WINDOW_MS,
                        pending(app, Config.ALARM_VISIT_BASE + k * 2 + j, i));
            }
        }
    }

    public static void cancelAll(Context ctx) {
        Context app = ctx.getApplicationContext();
        AlarmManager am = app.getSystemService(AlarmManager.class);
        for (int dayOffset = 0; dayOffset <= 1; dayOffset++) {
            for (int s = 0; s < ReminderPlan.SLOTS.size(); s++) {
                cancelOne(app, am, Config.ALARM_DOSE_BASE + dayOffset * 10 + s, Config.ACTION_DOSE_REMINDER);
            }
        }
        for (int rc = Config.ALARM_VISIT_BASE; rc < Config.ALARM_VISIT_BASE + Config.MAX_APPOINTMENT_ALARMS * 2; rc++) {
            cancelOne(app, am, rc, Config.ACTION_VISIT_REMINDER);
        }
    }

    private static void cancelOne(Context app, AlarmManager am, int rc, String action) {
        Intent i = new Intent(app, ReminderReceiver.class).setAction(action);
        PendingIntent pi = PendingIntent.getBroadcast(app, rc, i, PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);
        if (pi != null) { am.cancel(pi); pi.cancel(); }
    }

    private static PendingIntent pending(Context app, int rc, Intent i) {
        return PendingIntent.getBroadcast(app, rc, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }
}
