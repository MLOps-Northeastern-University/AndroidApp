package com.careloop.patient.checkin;

import android.content.Context;
import android.util.Log;

import com.careloop.patient.Config;
import com.careloop.patient.Prefs;
import com.careloop.patient.core.pack.Answers;
import com.careloop.patient.core.pack.CheckInResponse;
import com.careloop.patient.core.pack.Pack;
import com.careloop.patient.core.pack.PromptTimes;
import com.careloop.patient.core.pack.QuickCheckIn;
import com.careloop.patient.core.pack.SafetyRule;
import com.careloop.patient.core.plan.CarePlan;
import com.careloop.patient.core.reading.ClientIds;
import com.careloop.patient.core.sync.Outbox;
import com.careloop.patient.data.LocalStore;
import com.careloop.patient.notify.Notifications;
import com.careloop.patient.safety.Safety;
import com.careloop.patient.sync.WorkScheduler;

import org.json.JSONException;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * "How has your movement been?": the few-taps check-in about the last full hour, for a pack that asks about one
 * hour (Parkinson's). Asked on Today at any time, after a dose is logged, and at a few random times a day.
 */
public final class QuickCheckIns {
    private QuickCheckIns() {}

    /** Prompts are only asked in these hours, and inside the watch's recording hours when it records. */
    static final LocalTime DAY_FROM = LocalTime.of(9, 0);
    static final LocalTime DAY_TO = LocalTime.of(21, 0);

    /** The quick check-in for this care plan, or null when no pack fits. */
    public static QuickCheckIn of(CarePlan plan) {
        return plan == null ? null : QuickCheckIn.of(plan.packs);
    }

    /** The hour a check-in now is about: the last full one. */
    public static Instant hourNow() {
        return Pack.lastFullHour(Instant.now());
    }

    /** True when the patient already told us about this hour. */
    public static boolean answered(Context ctx, Instant hour) {
        return hour.equals(Prefs.get(ctx).quickHour());
    }

    /**
     * Saves the answers about {@code hour} to the outbox and starts a send. A care team's request waiting to be
     * answered is answered by this too (the pack asks nothing else). Returns the matching safety rules. Blocking.
     */
    public static List<SafetyRule> submit(Context ctx, QuickCheckIn quick, Answers answers, Instant hour, String trigger) {
        Context app = ctx.getApplicationContext();
        LocalStore store = LocalStore.get(app);
        Prefs prefs = Prefs.get(app);
        if (answers.asMap().isEmpty()) return Collections.emptyList();
        boolean asked = CheckInResponse.TRIGGER_CARE_TEAM.equals(prefs.pendingCheckInTrigger());
        String sent = asked ? CheckInResponse.TRIGGER_CARE_TEAM : trigger;
        Instant now = Instant.now();
        try {
            String id = ClientIds.random();
            store.enqueue(Outbox.RESPONSE, id, CheckInResponse.item(id, quick.pack, now, sent, answers, hour));
        } catch (JSONException | IllegalArgumentException e) {
            Log.w(Config.TAG, "movement check-in not saved: " + e.getMessage());
            return Collections.emptyList();
        }
        prefs.setQuickHour(hour);
        if (asked) {
            prefs.setPendingCheckInTrigger(null);
            prefs.setCheckInDoneDate(LocalDate.now());
            Notifications.cancel(app, Config.NOTIF_CHECKIN);
        }
        Notifications.cancel(app, Config.NOTIF_QUICK);
        Log.i(Config.TAG, "movement check-in saved, trigger " + sent);
        WorkScheduler.syncNow(app, WorkScheduler.REASON_ACTION, false, false);
        List<SafetyRule> hits = Safety.check(store.carePlan(), Safety.recentFacts(store, now), answers.facts());
        Safety.saveAnswers(store, answers.facts(), now);
        return hits;
    }

    /**
     * A replayed answer (the demo patient replay in the debug tools): saved and sent as the patient's own would be,
     * answered at {@code answeredAt}, but never checked against the safety rules, never kept for them, and it answers
     * no care team request. Returns its client_id, or null when it could not be saved. Blocking.
     */
    public static String submitReplayed(Context ctx, QuickCheckIn quick, Answers answers, Instant hour, Instant answeredAt,
                                         String trigger) {
        Context app = ctx.getApplicationContext();
        if (answers.asMap().isEmpty()) return null;
        String id = ClientIds.random();
        try {
            LocalStore.get(app).enqueue(Outbox.RESPONSE, id, CheckInResponse.item(id, quick.pack, answeredAt, trigger, answers, hour));
        } catch (JSONException | IllegalArgumentException e) {
            Log.w(Config.TAG, "replayed check-in not saved: " + e.getClass().getSimpleName());
            return null;
        }
        Prefs.get(app).setQuickHour(hour);   // Today does not ask about an hour the replay answered
        WorkScheduler.syncNow(app, WorkScheduler.REASON_ACTION, false, false);
        return id;
    }

    /** After a dose was logged: the movement question as a notification, unless this hour is answered. Blocking. */
    public static void askAfterDose(Context ctx) {
        Context app = ctx.getApplicationContext();
        if (of(LocalStore.get(app).carePlan()) == null) return;
        Instant hour = hourNow();
        if (!answered(app, hour)) Notifications.showQuickCheckIn(app, hour, CheckInResponse.TRIGGER_AFTER_DOSE);
    }

    /** A random prompt went off: ask, unless this hour is answered. Blocking. */
    public static void prompt(Context ctx) {
        Context app = ctx.getApplicationContext();
        if (of(LocalStore.get(app).carePlan()) == null) return;
        Instant hour = hourNow();
        if (!answered(app, hour)) Notifications.showQuickCheckIn(app, hour, CheckInResponse.TRIGGER_PROMPT);
    }

    /** The random prompt times of a day: in waking hours, inside the watch's hours, away from that day's doses. */
    public static List<LocalTime> promptTimes(Context ctx, CarePlan plan, LocalDate day) {
        Context app = ctx.getApplicationContext();
        LocalTime from = DAY_FROM, to = DAY_TO;
        if (plan.wantsWatch()) {
            // An hour after recording starts, so the hour asked about has wrist data too.
            LocalTime start = plan.settings.watch.from.plusHours(1);
            if (start.isAfter(from) && start.isAfter(plan.settings.watch.from)) from = start;
            if (plan.settings.watch.to.isBefore(to) && plan.settings.watch.to.isAfter(from)) to = plan.settings.watch.to;
        }
        ZoneId zone = ZoneId.systemDefault();
        List<LocalTime> doses = new ArrayList<>();
        for (LocalStore.DoseEntry e : LocalStore.get(app).doses(day.atStartOfDay(zone).toInstant(),
                day.plusDays(1).atStartOfDay(zone).toInstant())) {
            doses.add(e.dose.time);
        }
        return PromptTimes.pick(day, from, to, doses, Prefs.get(app).promptSeed());
    }
}
