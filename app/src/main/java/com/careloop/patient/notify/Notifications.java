package com.careloop.patient.notify;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

import com.careloop.patient.Config;
import com.careloop.patient.MainActivity;
import com.careloop.patient.R;
import com.careloop.patient.core.ReminderPlan;
import com.careloop.patient.data.Appointment;
import com.careloop.patient.reminders.DoseActionReceiver;

import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/**
 * Notification text never contains readings. Every notification is VISIBILITY_PRIVATE with a
 * generic public version, so medicine names and visit details never appear on the lock screen.
 */
public final class Notifications {
    private Notifications() {}

    public static void createChannels(Context ctx) {
        NotificationManager nm = ctx.getSystemService(NotificationManager.class);
        if (nm == null) return;
        nm.createNotificationChannel(new NotificationChannel(Config.CH_CHECKIN,
                ctx.getString(R.string.ch_checkin), NotificationManager.IMPORTANCE_DEFAULT));
        nm.createNotificationChannel(new NotificationChannel(Config.CH_NUDGES,
                ctx.getString(R.string.ch_nudges), NotificationManager.IMPORTANCE_DEFAULT));
        nm.createNotificationChannel(new NotificationChannel(Config.CH_STATUS,
                ctx.getString(R.string.ch_status), NotificationManager.IMPORTANCE_LOW));
        nm.createNotificationChannel(new NotificationChannel(Config.CH_MEDS,
                ctx.getString(R.string.ch_meds), NotificationManager.IMPORTANCE_DEFAULT));
        nm.createNotificationChannel(new NotificationChannel(Config.CH_VISITS,
                ctx.getString(R.string.ch_visits), NotificationManager.IMPORTANCE_DEFAULT));
    }

    public static void showCheckInPrompt(Context ctx) {
        NotificationCompat.Builder b = base(ctx, Config.CH_CHECKIN, Config.NOTIF_CHECKIN, Config.OPEN_CHECKIN,
                ctx.getString(R.string.notif_checkin_title), ctx.getString(R.string.notif_checkin_body))
                .setPublicVersion(publicVersion(ctx, Config.CH_CHECKIN));
        post(ctx, Config.NOTIF_CHECKIN, b);
    }

    public static void showStepNudge(Context ctx, int stepsShort, String doctorShortName, int minutes) {
        String steps = NumberFormat.getIntegerInstance().format(stepsShort);
        NotificationCompat.Builder b = base(ctx, Config.CH_NUDGES, Config.NOTIF_NUDGE, Config.OPEN_TODAY,
                ctx.getString(R.string.notif_nudge_title, steps),
                ctx.getString(R.string.walk_short, steps, doctorShortName, minutes))
                .setPublicVersion(publicVersion(ctx, Config.CH_NUDGES));
        post(ctx, Config.NOTIF_NUDGE, b);
    }

    public static void showWindowEnding(Context ctx, String endDateText) {
        NotificationCompat.Builder b = base(ctx, Config.CH_STATUS, Config.NOTIF_ENDING, Config.OPEN_TODAY,
                ctx.getString(R.string.notif_ending_title, endDateText), ctx.getString(R.string.notif_ending_body))
                .setPublicVersion(publicVersion(ctx, Config.CH_STATUS));
        post(ctx, Config.NOTIF_ENDING, b);
    }

    /** Label for a reminder slot, e.g. "Morning". */
    public static String slotLabel(Context ctx, String slot) {
        if (ReminderPlan.MIDDAY.equals(slot)) return ctx.getString(R.string.slot_midday);
        if (ReminderPlan.EVENING.equals(slot)) return ctx.getString(R.string.slot_evening);
        if (ReminderPlan.BEDTIME.equals(slot)) return ctx.getString(R.string.slot_bedtime);
        return ctx.getString(R.string.slot_morning);
    }

    public static void showDoseReminder(Context ctx, String slot, LocalDate date, List<String> names) {
        int id = Config.NOTIF_MEDS_BASE + ReminderPlan.SLOTS.indexOf(slot);
        Intent taken = new Intent(ctx, DoseActionReceiver.class)
                .setAction(Config.ACTION_DOSE_TAKEN)
                .putExtra("date", date.toString())
                .putExtra("slot", slot);
        PendingIntent takenPi = PendingIntent.getBroadcast(ctx, id, taken,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        String title = ctx.getString(R.string.notif_dose_title,
                slotLabel(ctx, slot).toLowerCase(Locale.getDefault()));
        NotificationCompat.Builder b = base(ctx, Config.CH_MEDS, id, Config.OPEN_CARE, title, String.join(", ", names))
                .addAction(R.drawable.ic_check_circle, ctx.getString(R.string.notif_dose_taken), takenPi)
                .setPublicVersion(publicVersion(ctx, Config.CH_MEDS));
        post(ctx, id, b);
    }

    public static void showVisitReminder(Context ctx, int index, Appointment a, boolean dayBefore) {
        int id = Config.NOTIF_VISIT_BASE + index;
        String title = ctx.getString(dayBefore ? R.string.notif_visit_tomorrow : R.string.notif_visit_soon, a.title);
        String when = a.start.withZoneSameInstant(ZoneId.systemDefault())
                .format(DateTimeFormatter.ofPattern("EEE MMM d, h:mm a", Locale.getDefault()));
        String body = a.location.isEmpty() ? when : when + ", " + a.location;
        NotificationCompat.Builder b = base(ctx, Config.CH_VISITS, id, Config.OPEN_CARE, title, body)
                .setPublicVersion(publicVersion(ctx, Config.CH_VISITS));
        post(ctx, id, b);
    }

    public static void cancelAll(Context ctx) {
        NotificationManagerCompat.from(ctx).cancelAll();
    }

    /** The lock-screen version: app name and a generic line, nothing else. */
    private static android.app.Notification publicVersion(Context ctx, String channel) {
        return new NotificationCompat.Builder(ctx, channel)
                .setSmallIcon(R.drawable.ic_stat_mednova)
                .setContentTitle(ctx.getString(R.string.app_name))
                .setContentText(ctx.getString(R.string.notif_public_text))
                .build();
    }

    private static NotificationCompat.Builder base(Context ctx, String channel, int id, String open,
                                                   String title, String body) {
        Intent intent = new Intent(ctx, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(Config.EXTRA_OPEN, open);
        PendingIntent pi = PendingIntent.getActivity(ctx, id, intent,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        return new NotificationCompat.Builder(ctx, channel)
                .setSmallIcon(R.drawable.ic_stat_mednova)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(body))
                .setAutoCancel(true)
                .setContentIntent(pi)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE);
    }

    private static void post(Context ctx, int id, NotificationCompat.Builder b) {
        if (ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return;
        NotificationManagerCompat nmc = NotificationManagerCompat.from(ctx);
        if (!nmc.areNotificationsEnabled()) return;
        nmc.notify(id, b.build());
    }
}
