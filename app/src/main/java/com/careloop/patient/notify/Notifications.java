package com.careloop.patient.notify;

import android.Manifest;
import android.app.Notification;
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
import com.careloop.patient.core.api.Message;
import com.careloop.patient.core.pack.Nudge;
import com.careloop.patient.core.pack.SafetyRule;
import com.careloop.patient.core.plan.Appointment;
import com.careloop.patient.core.plan.Medicine;
import com.careloop.patient.ui.Format;
import com.careloop.patient.reminders.DoseActionReceiver;
import com.careloop.patient.reminders.QuickCheckInReceiver;
import com.careloop.patient.core.pack.CheckInResponse;

/**
 * Every notification is VISIBILITY_PRIVATE with a generic public version, so medicine names, message text,
 * and lab names never show on the lock screen. Reading values never appear in any notification.
 */
public final class Notifications {
    private Notifications() {}

    public static void createChannels(Context ctx) {
        NotificationManager nm = ctx.getSystemService(NotificationManager.class);
        if (nm == null) return;
        channel(nm, Config.CH_DOSES, ctx.getString(R.string.ch_doses), NotificationManager.IMPORTANCE_HIGH);
        channel(nm, Config.CH_CHECKIN, ctx.getString(R.string.ch_checkin), NotificationManager.IMPORTANCE_DEFAULT);
        channel(nm, Config.CH_MESSAGES, ctx.getString(R.string.ch_messages), NotificationManager.IMPORTANCE_DEFAULT);
        channel(nm, Config.CH_APPOINTMENTS, ctx.getString(R.string.ch_appointments), NotificationManager.IMPORTANCE_DEFAULT);
        channel(nm, Config.CH_HELP, ctx.getString(R.string.ch_help), NotificationManager.IMPORTANCE_HIGH);
        channel(nm, Config.CH_NUDGES, ctx.getString(R.string.ch_nudges), NotificationManager.IMPORTANCE_DEFAULT);
        nm.deleteNotificationChannel("status");   // an empty channel from earlier builds
    }

    private static void channel(NotificationManager nm, String id, String name, int importance) {
        NotificationChannel c = new NotificationChannel(id, name, importance);
        c.setLockscreenVisibility(Notification.VISIBILITY_PRIVATE);
        nm.createNotificationChannel(c);
    }

    /** A message from the care team or the server. Tapping opens the screen the message names. */
    public static void showMessage(Context ctx, Message m) {
        int id = Config.NOTIF_MESSAGE_BASE + Math.floorMod(m.id.hashCode(), 900);
        String open = m.open == null ? Config.OPEN_MESSAGES : m.open;
        NotificationCompat.Builder b = base(ctx, Config.CH_MESSAGES, id, open, m.title, m.body)
                .setPublicVersion(publicVersion(ctx, Config.CH_MESSAGES));
        post(ctx, id, b);
    }

    /** Several new messages at once: one summary instead of a burst. */
    public static void showMessages(Context ctx, int count) {
        int id = Config.NOTIF_MESSAGE_BASE + 999;
        NotificationCompat.Builder b = base(ctx, Config.CH_MESSAGES, id, Config.OPEN_MESSAGES,
                ctx.getResources().getQuantityString(R.plurals.notif_messages_title, count, count),
                ctx.getString(R.string.notif_messages_body))
                .setPublicVersion(publicVersion(ctx, Config.CH_MESSAGES));
        post(ctx, id, b);
    }

    public static void showRequestUpdate(Context ctx, String clientId, String title, String body) {
        int id = Config.NOTIF_REQUEST_BASE + Math.floorMod(clientId.hashCode(), 900);
        NotificationCompat.Builder b = base(ctx, Config.CH_MESSAGES, id, Config.OPEN_REQUESTS, title, body)
                .setPublicVersion(publicVersion(ctx, Config.CH_MESSAGES));
        post(ctx, id, b);
    }

    public static void showLabAdded(Context ctx) {
        NotificationCompat.Builder b = base(ctx, Config.CH_MESSAGES, Config.NOTIF_LAB, Config.OPEN_LABS,
                ctx.getString(R.string.notif_lab_title), ctx.getString(R.string.notif_lab_body))
                .setPublicVersion(publicVersion(ctx, Config.CH_MESSAGES));
        post(ctx, Config.NOTIF_LAB, b);
    }

    public static void showCheckIn(Context ctx, boolean careTeamAsked) {
        if (com.careloop.patient.debugtools.DemoMode.isReplaying(ctx)) return;   // the replay answers them
        NotificationCompat.Builder b = base(ctx, Config.CH_CHECKIN, Config.NOTIF_CHECKIN, Config.OPEN_CHECKIN,
                ctx.getString(careTeamAsked ? R.string.notif_checkin_asked_title : R.string.notif_checkin_title),
                ctx.getString(R.string.notif_checkin_body))
                .setPublicVersion(publicVersion(ctx, Config.CH_CHECKIN));
        post(ctx, Config.NOTIF_CHECKIN, b);
    }

    /** How long a movement prompt stays: after that its hour is too far back to remember well. */
    private static final long QUICK_TIMEOUT_MS = 3L * 60L * 60L * 1000L;

    /**
     * "How has your movement been?" about one hour, with three answers. Good is saved from the notification;
     * Stiff or slow and Extra movement open the check-in to ask how much. After a dose it starts "Dose noted".
     */
    public static void showQuickCheckIn(Context ctx, java.time.Instant hour, String trigger) {
        if (com.careloop.patient.debugtools.DemoMode.isReplaying(ctx)) return;   // the replay answers them
        boolean afterDose = CheckInResponse.TRIGGER_AFTER_DOSE.equals(trigger);
        String body = ctx.getString(R.string.quick_notif_body, Format.hourSpan(ctx, hour));
        NotificationCompat.Builder b = base(ctx, Config.CH_CHECKIN, Config.NOTIF_QUICK, Config.OPEN_QUICK,
                ctx.getString(afterDose ? R.string.quick_notif_title_after_dose : R.string.quick_notif_title), body)
                .setContentIntent(quickOpen(ctx, 0, hour, trigger, null))
                .addAction(0, ctx.getString(R.string.quick_stiff), quickOpen(ctx, 1, hour, trigger, -1))
                .addAction(0, ctx.getString(R.string.quick_good), quickGood(ctx, hour, trigger))
                .addAction(0, ctx.getString(R.string.quick_extra), quickOpen(ctx, 2, hour, trigger, 1))
                .setTimeoutAfter(QUICK_TIMEOUT_MS)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setPublicVersion(publicVersion(ctx, Config.CH_CHECKIN));
        post(ctx, Config.NOTIF_QUICK, b);
    }

    private static PendingIntent quickOpen(Context ctx, int which, java.time.Instant hour, String trigger, Integer move) {
        Intent intent = new Intent(ctx, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(Config.EXTRA_OPEN, Config.OPEN_QUICK)
                .putExtra(Config.EXTRA_QUICK_HOUR, hour.toEpochMilli())
                .putExtra(Config.EXTRA_QUICK_TRIGGER, trigger);
        if (move != null) intent.putExtra(Config.EXTRA_QUICK_MOVE, (int) move);
        return PendingIntent.getActivity(ctx, Config.NOTIF_QUICK * 4 + which, intent,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private static PendingIntent quickGood(Context ctx, java.time.Instant hour, String trigger) {
        Intent i = new Intent(ctx, QuickCheckInReceiver.class)
                .setAction(QuickCheckInReceiver.ACTION_GOOD)
                .putExtra(Config.EXTRA_QUICK_HOUR, hour.toEpochMilli())
                .putExtra(Config.EXTRA_QUICK_TRIGGER, trigger);
        return PendingIntent.getBroadcast(ctx, Config.NOTIF_QUICK * 4 + 3, i,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private static final String DOSE_IDS = "careloop_dose_notifications";
    private static final String NEXT_DOSE_SLOT = "next";
    private static final int DOSE_SLOTS = 1000;
    /** More doses than this remembered (missed ones are never marked) and the oldest ids are let go. */
    private static final int DOSE_IDS_KEPT = 200;

    private static android.content.SharedPreferences doseIds(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(DOSE_IDS, Context.MODE_PRIVATE);
    }

    /**
     * The notification id of a dose: handed out in turn and kept until the dose is marked, so two pending doses
     * never share one. With a hash they could, and then one reminder replaced the other and its Taken and Skip
     * buttons marked the wrong dose.
     */
    public static synchronized int doseId(Context ctx, String clientId) {
        android.content.SharedPreferences sp = doseIds(ctx);
        int slot = sp.getInt(clientId, -1);
        if (slot < 0) {
            slot = sp.getInt(NEXT_DOSE_SLOT, 0);
            android.content.SharedPreferences.Editor e = sp.edit();
            if (sp.getAll().size() > DOSE_IDS_KEPT) e.clear();
            e.putInt(clientId, slot).putInt(NEXT_DOSE_SLOT, (slot + 1) % DOSE_SLOTS).apply();
        }
        return Config.NOTIF_DOSE_BASE + slot;
    }

    /** The dose's reminder is no longer needed: removes it and frees its id. */
    public static synchronized void cancelDose(Context ctx, String clientId) {
        android.content.SharedPreferences sp = doseIds(ctx);
        int slot = sp.getInt(clientId, -1);
        if (slot < 0) return;
        cancel(ctx, Config.NOTIF_DOSE_BASE + slot);
        sp.edit().remove(clientId).apply();
    }

    /** "Time for Metformin", with Taken and Skip. The medicine name is hidden on the lock screen. */
    public static void showDose(Context ctx, String clientId, Medicine m) {
        if (com.careloop.patient.debugtools.DemoMode.isReplaying(ctx)) return;   // the replay logs the diary's doses
        int id = doseId(ctx, clientId);
        String body = m.instructions == null ? m.dose : ctx.getString(R.string.notif_dose_body, m.dose, m.instructions);
        NotificationCompat.Builder b = base(ctx, Config.CH_DOSES, id, Config.OPEN_MEDICINES,
                ctx.getString(R.string.notif_dose_title, m.name), body)
                .addAction(R.drawable.ic_check_circle, ctx.getString(R.string.dose_taken),
                        doseAction(ctx, id, 0, clientId, DoseActionReceiver.ACTION_TAKEN))
                .addAction(R.drawable.ic_close, ctx.getString(R.string.dose_skip),
                        doseAction(ctx, id, 1, clientId, DoseActionReceiver.ACTION_SKIPPED))
                .addAction(R.drawable.ic_event, ctx.getString(R.string.dose_snooze),
                        doseAction(ctx, id, 2, clientId, DoseActionReceiver.ACTION_SNOOZE))
                .setGroup(Config.CH_DOSES)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setPublicVersion(publicVersion(ctx, Config.CH_DOSES));
        post(ctx, id, b);
    }

    private static PendingIntent doseAction(Context ctx, int id, int which, String clientId, String action) {
        Intent i = new Intent(ctx, DoseActionReceiver.class)
                .setAction(action)
                .putExtra(DoseActionReceiver.EXTRA_CLIENT_ID, clientId);
        return PendingIntent.getBroadcast(ctx, id * 3 + which, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    public static void showMedicinesChanged(Context ctx) {
        NotificationCompat.Builder b = base(ctx, Config.CH_DOSES, Config.NOTIF_MEDICINES_CHANGED,
                Config.OPEN_MEDICINES_CHANGED, ctx.getString(R.string.notif_meds_changed_title),
                ctx.getString(R.string.notif_meds_changed_body))
                .setPublicVersion(publicVersion(ctx, Config.CH_DOSES));
        post(ctx, Config.NOTIF_MEDICINES_CHANGED, b);
    }

    /** A safety rule matched a new reading. The title comes from the pack; no reading value is shown. */
    public static void showHelp(Context ctx, SafetyRule rule) {
        String title = rule.title != null ? rule.title
                : ctx.getString(SafetyRule.SHOW_CALL_911.equals(rule.show) ? R.string.help_911_title
                : SafetyRule.SHOW_CALL_CARE_TEAM.equals(rule.show) ? R.string.help_team_title : R.string.help_info_title);
        NotificationCompat.Builder b = base(ctx, Config.CH_HELP, Config.NOTIF_SAFETY, Config.OPEN_HELP, title,
                ctx.getString(R.string.notif_help_body));
        // base() made a PendingIntent with the same request code, and Android keeps one per code, so this must
        // come after it: FLAG_UPDATE_CURRENT then leaves the rule id in, and the tap opens Help, not Today.
        Intent intent = new Intent(ctx, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(Config.EXTRA_OPEN, Config.OPEN_HELP)
                .putExtra(Config.EXTRA_RULE_ID, rule.id);
        PendingIntent pi = PendingIntent.getActivity(ctx, Config.NOTIF_SAFETY, intent,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        b.setContentIntent(pi)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setPublicVersion(publicVersion(ctx, Config.CH_HELP));
        post(ctx, Config.NOTIF_SAFETY, b);
    }

    public static void showAppointment(Context ctx, Appointment a, String doctor, boolean dayBefore) {
        int id = Config.NOTIF_APPOINTMENT_BASE + Math.floorMod((a.id + dayBefore).hashCode(), 900);
        String with = a.with == null ? doctor : a.with;
        String when = Format.time(a.start.atZone(java.time.ZoneId.systemDefault()).toLocalTime());
        NotificationCompat.Builder b = base(ctx, Config.CH_APPOINTMENTS, id, Config.OPEN_CARE,
                ctx.getString(dayBefore ? R.string.notif_appt_tomorrow : R.string.notif_appt_soon),
                ctx.getString(R.string.notif_appt_body, with, when))
                .setPublicVersion(publicVersion(ctx, Config.CH_APPOINTMENTS));
        post(ctx, id, b);
    }

    public static void showAppointmentsChanged(Context ctx) {
        int id = Config.NOTIF_APPOINTMENT_BASE + 999;
        NotificationCompat.Builder b = base(ctx, Config.CH_APPOINTMENTS, id, Config.OPEN_CARE,
                ctx.getString(R.string.notif_appts_changed_title), ctx.getString(R.string.notif_appts_changed_body))
                .setPublicVersion(publicVersion(ctx, Config.CH_APPOINTMENTS));
        post(ctx, id, b);
    }

    /** A nudge from the on-device model, in the pack's words. Never the score. */
    public static void showNudge(Context ctx, Nudge n) {
        NotificationCompat.Builder b = base(ctx, Config.CH_NUDGES, Config.NOTIF_NUDGE, Config.OPEN_TODAY, n.title, n.body)
                .setPublicVersion(publicVersion(ctx, Config.CH_NUDGES));
        post(ctx, Config.NOTIF_NUDGE, b);
    }

    public static void cancel(Context ctx, int id) {
        NotificationManagerCompat.from(ctx).cancel(id);
    }

    public static void cancelAll(Context ctx) {
        NotificationManagerCompat.from(ctx).cancelAll();
        doseIds(ctx).edit().clear().apply();
    }

    /** The lock-screen version: the app name and a generic line, nothing else. */
    public static Notification publicVersion(Context ctx, String channel) {
        return new NotificationCompat.Builder(ctx, channel)
                .setSmallIcon(R.drawable.ic_stat_careloop)
                .setContentTitle(ctx.getString(R.string.app_name))
                .setContentText(ctx.getString(R.string.notif_public_text))
                .build();
    }

    public static PendingIntent openIntent(Context ctx, int requestCode, String open) {
        Intent intent = new Intent(ctx, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(Config.EXTRA_OPEN, open);
        return PendingIntent.getActivity(ctx, requestCode, intent,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    public static NotificationCompat.Builder base(Context ctx, String channel, int id, String open,
                                                  String title, String body) {
        return new NotificationCompat.Builder(ctx, channel)
                .setSmallIcon(R.drawable.ic_stat_careloop)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(body))
                .setAutoCancel(true)
                .setContentIntent(openIntent(ctx, id, open))
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE);
    }

    public static void post(Context ctx, int id, NotificationCompat.Builder b) {
        if (ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return;
        NotificationManagerCompat nmc = NotificationManagerCompat.from(ctx);
        if (!nmc.areNotificationsEnabled()) return;
        nmc.notify(id, b.build());
    }
}
