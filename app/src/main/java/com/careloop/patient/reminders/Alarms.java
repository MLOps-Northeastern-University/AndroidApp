package com.careloop.patient.reminders;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;

import com.careloop.patient.Prefs;
import com.careloop.patient.checkin.CheckIns;
import com.careloop.patient.checkin.QuickCheckIns;
import com.careloop.patient.core.plan.Appointment;
import com.careloop.patient.core.plan.CarePlan;
import com.careloop.patient.data.LocalStore;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Every alarm the app sets: medicine doses, the daily check-in, and appointment reminders. Uses
 * AlarmManager.setWindow with a 15-minute window, so no exact-alarm permission is needed. Each alarm is
 * keyed by a URI like careloop://alarm/dose/{client_id}; the keys are kept so every alarm can be cancelled.
 */
public final class Alarms {
    private Alarms() {}

    public static final String KIND_DOSE = "dose";
    public static final String KIND_CHECKIN = "checkin";
    public static final String KIND_APPOINTMENT = "appointment";
    /** One of the few random "how has your movement been?" prompts a day. */
    public static final String KIND_PROMPT = "prompt";
    /** A dose reminder pushed back by Snooze. Its own kind, so setting the dose alarms again keeps it. */
    public static final String KIND_SNOOZE = "snooze";
    static final Duration SNOOZE = Duration.ofMinutes(10);
    static final String DAY_BEFORE = "24h";
    static final String TWO_HOURS = "2h";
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

    /**
     * A reminder for each pending dose in the next 48 hours, at the patient's reminder time for that slot.
     * Cancels the alarms of doses that are marked or gone, and sets the ones ahead. An alarm whose time has
     * just passed is left alone: with a 15-minute window it may still be waiting to fire, and cancelling it
     * there would lose the reminder. A fired alarm forgets itself (see {@link #fired}).
     */
    public static synchronized void rescheduleDoses(Context ctx) {
        Context app = ctx.getApplicationContext();
        Prefs prefs = Prefs.get(app);
        if (!prefs.isEnrolled() || prefs.isEnded()) {
            cancelKind(app, KIND_DOSE);
            return;
        }
        Instant now = Instant.now();
        ZoneId zone = ZoneId.systemDefault();
        Map<String, Instant> want = new HashMap<>();
        for (LocalStore.DoseEntry e : LocalStore.get(app).doses(now.minus(Duration.ofHours(12)), now.plus(DOSE_HORIZON))) {
            if (!e.isPending()) continue;
            want.put(e.dose.clientId(), e.dose.reminderAt(prefs.reminderTime(e.dose.medicineId, e.dose.time), zone));
        }
        reconcile(app, KIND_DOSE, want);
    }

    /**
     * Makes the set alarms of one kind match {@code want}: sets the ones ahead (replacing the old time), and
     * cancels the ones no longer wanted. One whose time passed less than a window ago is left alone, since
     * setWindow may not have fired it yet; older ones have fired or are stale and are cancelled.
     */
    static synchronized void reconcile(Context app, String kind, Map<String, Instant> want) {
        Instant now = Instant.now();
        Instant windowStart = now.minusMillis(WINDOW_MS);
        for (String key : new HashSet<>(sp(app).getStringSet(kind, new HashSet<>()))) {
            Instant at = want.get(key);
            boolean ahead = at != null && at.isAfter(now);
            boolean waiting = at != null && !ahead && at.isAfter(windowStart);
            if (!ahead && !waiting) cancel(app, kind, key);
        }
        for (Map.Entry<String, Instant> e : want.entrySet()) {
            if (e.getValue().isAfter(now)) set(app, kind, e.getKey(), e.getValue());
        }
    }

    /** An alarm went off: it is no longer waiting, so the next refresh will not count it as set. */
    static synchronized void fired(Context ctx, String kind, String key) {
        Set<String> keys = new HashSet<>(sp(ctx).getStringSet(kind, new HashSet<>()));
        if (keys.remove(key)) sp(ctx).edit().putStringSet(kind, keys).apply();
    }

    static synchronized void cancel(Context ctx, String kind, String key) {
        AlarmManager am = ctx.getSystemService(AlarmManager.class);
        PendingIntent pi = pending(ctx, uri(kind, key), PendingIntent.FLAG_NO_CREATE);
        if (pi != null && am != null) {
            am.cancel(pi);
            pi.cancel();
        }
        fired(ctx, kind, key);
    }

    /**
     * The next daily check-in: today if its time is still ahead and it is not done yet, else tomorrow. A plan with
     * the movement check-in has the random prompts instead.
     */
    public static void rescheduleCheckIn(Context ctx) {
        Context app = ctx.getApplicationContext();
        Prefs prefs = Prefs.get(app);
        CarePlan plan = LocalStore.get(app).carePlan();
        LocalTime t = plan == null ? null : CheckIns.dailyTime(plan);
        Map<String, Instant> want = new HashMap<>();
        boolean quick = QuickCheckIns.of(plan) != null;
        if (prefs.isEnrolled() && !prefs.isEnded() && t != null && !plan.questions().isEmpty() && !quick) {
            ZoneId zone = ZoneId.systemDefault();
            LocalDate today = LocalDate.now(zone);
            if (!CheckIns.doneToday(app)) want.put(today.toString(), today.atTime(t).atZone(zone).toInstant());
            want.put(today.plusDays(1).toString(), today.plusDays(1).atTime(t).atZone(zone).toInstant());
        }
        reconcile(app, KIND_CHECKIN, want);
        reschedulePrompts(app);
    }

    /** Today's random movement prompts still ahead, and tomorrow's. Keyed by day and time, e.g. 2026-11-20_14:35. */
    public static synchronized void reschedulePrompts(Context ctx) {
        Context app = ctx.getApplicationContext();
        Prefs prefs = Prefs.get(app);
        CarePlan plan = LocalStore.get(app).carePlan();
        Map<String, Instant> want = new HashMap<>();
        if (prefs.isEnrolled() && !prefs.isEnded() && QuickCheckIns.of(plan) != null) {
            ZoneId zone = ZoneId.systemDefault();
            LocalDate today = LocalDate.now(zone);
            for (LocalDate day : new LocalDate[] {today, today.plusDays(1)}) {
                if (plan.monitoring.state(day) != com.careloop.patient.core.plan.Monitoring.STATE_ACTIVE) continue;
                for (LocalTime t : QuickCheckIns.promptTimes(app, plan, day)) {
                    want.put(day + "_" + t, day.atTime(t).atZone(zone).toInstant());
                }
            }
        }
        reconcile(app, KIND_PROMPT, want);
    }

    /** The day before and 2 hours before each upcoming appointment that is not cancelled. */
    public static void rescheduleAppointments(Context ctx) {
        Context app = ctx.getApplicationContext();
        Prefs prefs = Prefs.get(app);
        CarePlan plan = LocalStore.get(app).carePlan();
        Map<String, Instant> want = new HashMap<>();
        if (prefs.isEnrolled() && !prefs.isEnded() && plan != null) {
            for (Appointment a : plan.appointments) {
                if (a.isCancelled() || a.start == null || a.id == null) continue;
                want.put(a.id + "_" + DAY_BEFORE, a.start.minus(Duration.ofHours(24)));
                want.put(a.id + "_" + TWO_HOURS, a.start.minus(Duration.ofHours(2)));
            }
        }
        reconcile(app, KIND_APPOINTMENT, want);
    }

    /** The dose reminder again in 10 minutes. The receiver shows it only if the dose is still not marked. */
    public static void snooze(Context ctx, String doseClientId) {
        set(ctx.getApplicationContext(), KIND_SNOOZE, doseClientId, Instant.now().plus(SNOOZE));
    }

    /** Sets every alarm again: after a boot, a time change, or a new care plan. */
    public static void rescheduleAll(Context ctx) {
        rescheduleDoses(ctx);
        rescheduleCheckIn(ctx);
        rescheduleAppointments(ctx);
    }

    public static void cancelAll(Context ctx) {
        Context app = ctx.getApplicationContext();
        for (String kind : new HashSet<>(sp(app).getAll().keySet())) cancelKind(app, kind);
    }
}
