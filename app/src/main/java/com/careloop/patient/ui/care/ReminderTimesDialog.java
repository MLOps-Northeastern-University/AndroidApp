package com.careloop.patient.ui.care;

import android.content.Context;
import android.text.format.DateFormat;

import androidx.fragment.app.Fragment;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.timepicker.MaterialTimePicker;
import com.google.android.material.timepicker.TimeFormat;
import com.careloop.patient.CareLoopApp;
import com.careloop.patient.Prefs;
import com.careloop.patient.R;
import com.careloop.patient.core.ReminderPlan;
import com.careloop.patient.notify.Notifications;
import com.careloop.patient.reminders.ReminderScheduler;
import com.careloop.patient.widget.WidgetUpdater;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Lists the four reminder slots; tapping one opens a time picker. */
public final class ReminderTimesDialog {
    private ReminderTimesDialog() {}

    public static void show(Fragment f, Runnable onChanged) {
        Context ctx = f.requireContext();
        Prefs prefs = Prefs.get(ctx);
        DateTimeFormatter hm = DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault());
        String[] items = new String[ReminderPlan.SLOTS.size()];
        for (int i = 0; i < items.length; i++) {
            String slot = ReminderPlan.SLOTS.get(i);
            items[i] = ctx.getString(R.string.slot_with_time, Notifications.slotLabel(ctx, slot),
                    prefs.getSlotTime(slot).format(hm));
        }
        new MaterialAlertDialogBuilder(ctx)
                .setTitle(R.string.reminder_times_title)
                .setItems(items, (d, which) -> pickTime(f, ReminderPlan.SLOTS.get(which), onChanged))
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private static void pickTime(Fragment f, String slot, Runnable onChanged) {
        if (!f.isAdded()) return;
        Context ctx = f.requireContext();
        LocalTime current = Prefs.get(ctx).getSlotTime(slot);
        MaterialTimePicker picker = new MaterialTimePicker.Builder()
                .setTimeFormat(DateFormat.is24HourFormat(ctx) ? TimeFormat.CLOCK_24H : TimeFormat.CLOCK_12H)
                .setHour(current.getHour())
                .setMinute(current.getMinute())
                .setTitleText(Notifications.slotLabel(ctx, slot))
                .build();
        Context app = ctx.getApplicationContext();
        picker.addOnPositiveButtonClickListener(v -> {
            Prefs.get(app).setSlotTime(slot, LocalTime.of(picker.getHour(), picker.getMinute()));
            CareLoopApp.io(() -> {
                ReminderScheduler.scheduleNext48h(app);
                WidgetUpdater.updateAll(app);
            });
            if (onChanged != null) onChanged.run();
        });
        picker.show(f.getChildFragmentManager(), "reminder_time_" + slot);
    }
}
