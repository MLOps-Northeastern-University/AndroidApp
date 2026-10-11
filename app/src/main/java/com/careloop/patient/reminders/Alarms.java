package com.careloop.patient.reminders;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;

import com.careloop.patient.Prefs;
import com.careloop.patient.data.LocalStore;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.Set;

/**
 * Every alarm the app sets: medicine doses, the daily check-in, and appointment reminders. Uses
 * AlarmManager.setWindow with a 15-minute window, so no exact-alarm permission is needed. Each alarm is
 * keyed by a URI like careloop://alarm/dose/{client_id}; the keys are kept so every alarm can be cancelled.
 */
public final class Alarms {
    private Alarms() {}

    public static final String KIND_DOSE = "dose";
    static final long WINDOW_MS = Duration.ofMinutes(15).toMillis();
    private static final Duration DOSE_HORIZON = Duration.ofHours(48);
    private static final String FILE = "careloop_alarms";

    static Uri uri(String kind, String key) {
        return new Uri.Builder().scheme("careloop").authority("alarm").appendPath(kind).appendPath(key).build();
    }

    private static PendingIntent pending(Context ctx, Uri uri, int flags) {
        Intent i = new Intent(ctx, ReminderReceiver.class).setData(uri);
        return PendingIntent.getBroadcast(ctx, 0, i, PendingIntent.FLAG_IMMUTABLE | flags);
    }

    private static SharedPreferences sp(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    static synchronized void set(Context ctx, String kind, String key, Instant at) {
        if (at.isBefore(Instant.now())) return;
        AlarmManager am = ctx.getSystemService(AlarmManager.class);
        if (am == null) return;
        Uri uri = uri(kind, key);
        am.setWindow(AlarmManager.RTC_WAKEUP, at.toEpochMilli(), WINDOW_MS,
                pending(ctx, uri, PendingIntent.FLAG_UPDATE_CURRENT));
        Set<String> keys = new HashSet<>(sp(ctx).getStringSet(kind, new HashSet<>()));
        keys.add(key);
        sp(ctx).edit().putStringSet(kind, keys).apply();
    }

    static synchronized void cancelKind(Context ctx, String kind) {
        AlarmManager am = ctx.getSystemService(AlarmManager.class);
        Set<String> keys = sp(ctx).getStringSet(kind, new HashSet<>());
        for (String key : keys) {
            PendingIntent pi = pending(ctx, uri(kind, key), PendingIntent.FLAG_NO_CREATE);
            if (pi != null && am != null) {
                am.cancel(pi);
                pi.cancel();
            }
        }
        sp(ctx).edit().remove(kind).apply();
    }

    /** A reminder for each pending dose in the next 48 hours, at the patient's reminder time for that slot. */
    public static void rescheduleDoses(Context ctx) {
        Context app = ctx.getApplicationContext();
        cancelKind(app, KIND_DOSE);
        Prefs prefs = Prefs.get(app);
        if (!prefs.isEnrolled() || prefs.isEnded()) return;
        Instant now = Instant.now();
        ZoneId zone = ZoneId.systemDefault();
        for (LocalStore.DoseEntry e : LocalStore.get(app).doses(now.minus(Duration.ofHours(12)), now.plus(DOSE_HORIZON))) {
            if (!e.isPending()) continue;
            Instant at = e.dose.date.atTime(prefs.reminderTime(e.dose.medicineId, e.dose.time)).atZone(zone).toInstant();
            set(app, KIND_DOSE, e.dose.clientId(), at);
        }
    }

    /** Sets every alarm again: after a boot, a time change, or a new care plan. */
    public static void rescheduleAll(Context ctx) {
        rescheduleDoses(ctx);
    }

    public static void cancelAll(Context ctx) {
        Context app = ctx.getApplicationContext();
        for (String kind : new HashSet<>(sp(app).getAll().keySet())) cancelKind(app, kind);
    }
}
