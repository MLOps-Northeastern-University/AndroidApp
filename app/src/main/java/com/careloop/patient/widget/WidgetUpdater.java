package com.careloop.patient.widget;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.util.Log;
import android.util.SizeF;
import android.view.View;
import android.widget.RemoteViews;

import com.careloop.patient.Config;
import com.careloop.patient.MainActivity;
import com.careloop.patient.Prefs;
import com.careloop.patient.R;
import com.careloop.patient.core.AdherenceRules;
import com.careloop.patient.core.DailySummary;
import com.careloop.patient.core.RecoveryWindow;
import com.careloop.patient.core.ReminderPlan;
import com.careloop.patient.crypto.VaultException;
import com.careloop.patient.data.CarePlan;
import com.careloop.patient.data.RecoveryRepository;
import com.careloop.patient.privacy.WindowGuard;

import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Builds the widget. It shows only the recovery day, today's step count, and the next medicine time.
 * It never shows vitals, medicine names, or care team names. Blocking: call off the main thread.
 */
public final class WidgetUpdater {
    private WidgetUpdater() {}

    public static void updateAll(Context ctx) {
        Context app = ctx.getApplicationContext();
        AppWidgetManager awm = AppWidgetManager.getInstance(app);
        int[] ids = awm.getAppWidgetIds(new ComponentName(app, RecoveryWidgetProvider.class));
        if (ids == null || ids.length == 0) return;

        RemoteViews small = new RemoteViews(app.getPackageName(), R.layout.widget_recovery_small);
        RemoteViews medium = new RemoteViews(app.getPackageName(), R.layout.widget_recovery_medium);
        Prefs prefs = Prefs.get(app);
        RecoveryWindow w = WindowGuard.window(app);

        if (prefs.isShredDone()) {
            message(small, medium, app.getString(R.string.widget_ended));
        } else if (!prefs.hasEnrollment() || w == null) {
            message(small, medium, app.getString(R.string.widget_setup));
        } else {
            fill(app, prefs, w, small, medium);
        }

        Intent open = new Intent(app, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pi = PendingIntent.getActivity(app, 0, open,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        small.setOnClickPendingIntent(R.id.widget_root, pi);
        medium.setOnClickPendingIntent(R.id.widget_root, pi);

        Map<SizeF, RemoteViews> sizes = new HashMap<>();
        sizes.put(new SizeF(110f, 40f), small);
        sizes.put(new SizeF(250f, 40f), medium);
        awm.updateAppWidget(ids, new RemoteViews(sizes));
    }

    private static void message(RemoteViews small, RemoteViews medium, String text) {
        small.setTextViewText(R.id.widget_day, text);
        small.setViewVisibility(R.id.widget_steps_short, View.GONE);
        medium.setTextViewText(R.id.widget_day_long, text);
        medium.setViewVisibility(R.id.widget_left, View.GONE);
        medium.setViewVisibility(R.id.widget_steps, View.GONE);
        medium.setViewVisibility(R.id.widget_progress, View.GONE);
        medium.setViewVisibility(R.id.widget_next, View.GONE);
    }

    private static void fill(Context app, Prefs prefs, RecoveryWindow w, RemoteViews small, RemoteViews medium) {
        LocalDate today = LocalDate.now();
        int day = Math.max(1, Math.min(w.dayNumber(today), w.lengthDays));
        int left = w.daysLeft(today);
        NumberFormat nf = NumberFormat.getIntegerInstance();

        long steps = 0L;
        int goal = 0;
        String next = null;
        boolean hideNext = true;
        try {
            RecoveryRepository repo = RecoveryRepository.get(app);
            List<DailySummary> s = repo.getSummariesSync(today, today);
            if (!s.isEmpty() && s.get(0).steps != null) steps = s.get(0).steps;
            CarePlan plan = repo.getCarePlanSync();
            if (plan != null) {
                goal = plan.stepGoal;
                List<ReminderPlan.Dose> due = ReminderPlan.dosesFor(today, plan.medications);
                if (!due.isEmpty()) {
                    List<AdherenceRules.DoseRecord> records = repo.getDoseRecordsSync(today, today);
                    Map<String, LocalTime> times = prefs.getSlotTimes();
                    LocalDateTime now = LocalDateTime.now();
                    boolean allTaken = true;
                    String nextSlot = null;
                    for (String slot : ReminderPlan.SLOTS) {
                        boolean slotOpen = false;
                        for (ReminderPlan.Dose d : due) {
                            if (d.slot.equals(slot) && !taken(records, today, d)) slotOpen = true;
                        }
                        if (slotOpen) allTaken = false;
                        if (slotOpen && nextSlot == null && today.atTime(times.get(slot)).isAfter(now)) nextSlot = slot;
                    }
                    if (nextSlot != null) {
                        next = app.getString(R.string.widget_next_meds, times.get(nextSlot)
                                .format(DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault())));
                        hideNext = false;
                    } else if (allTaken) {
                        next = app.getString(R.string.widget_all_taken);
                        hideNext = false;
                    }
                }
            }
        } catch (VaultException e) {
            Log.w(Config.TAG, "widget data unavailable: " + e.getClass().getSimpleName());
        }

        small.setTextViewText(R.id.widget_day, app.getString(R.string.widget_day, day));
        small.setTextViewText(R.id.widget_steps_short, app.getString(R.string.widget_steps_short, nf.format(steps)));
        small.setViewVisibility(R.id.widget_steps_short, View.VISIBLE);

        medium.setTextViewText(R.id.widget_day_long, app.getString(R.string.widget_day_long, day, w.lengthDays));
        medium.setTextViewText(R.id.widget_left,
                app.getResources().getQuantityString(R.plurals.window_days_left, left, left));
        medium.setViewVisibility(R.id.widget_left, View.VISIBLE);
        medium.setTextViewText(R.id.widget_steps, app.getString(R.string.widget_steps, nf.format(steps), nf.format(goal)));
        medium.setViewVisibility(R.id.widget_steps, View.VISIBLE);
        medium.setProgressBar(R.id.widget_progress, 1000,
                goal <= 0 ? 0 : (int) Math.min(1000L, steps * 1000L / goal), false);
        medium.setViewVisibility(R.id.widget_progress, View.VISIBLE);
        if (hideNext) {
            medium.setViewVisibility(R.id.widget_next, View.GONE);
        } else {
            medium.setTextViewText(R.id.widget_next, next);
            medium.setViewVisibility(R.id.widget_next, View.VISIBLE);
        }
    }

    private static boolean taken(List<AdherenceRules.DoseRecord> records, LocalDate date, ReminderPlan.Dose d) {
        for (AdherenceRules.DoseRecord r : records) {
            if (r.date.equals(date) && r.slot.equals(d.slot) && r.medIndex == d.medIndex
                    && r.status == AdherenceRules.TAKEN) {
                return true;
            }
        }
        return false;
    }
}
