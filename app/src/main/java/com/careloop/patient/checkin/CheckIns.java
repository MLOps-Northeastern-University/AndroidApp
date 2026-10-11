package com.careloop.patient.checkin;

import android.content.Context;
import android.util.Log;

import com.careloop.patient.Config;
import com.careloop.patient.Prefs;
import com.careloop.patient.core.pack.Answers;
import com.careloop.patient.core.pack.CheckInResponse;
import com.careloop.patient.core.pack.Pack;
import com.careloop.patient.core.pack.Question;
import com.careloop.patient.core.pack.SafetyRule;
import com.careloop.patient.core.plan.CarePlan;
import com.careloop.patient.core.reading.ClientIds;
import com.careloop.patient.core.sync.Outbox;
import com.careloop.patient.data.LocalStore;
import com.careloop.patient.notify.Notifications;
import com.careloop.patient.reminders.Alarms;
import com.careloop.patient.safety.Safety;
import com.careloop.patient.sync.WorkScheduler;

import org.json.JSONException;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Collections;
import java.util.List;

/** The pack questionnaire: when it is due, and what happens to the answers. */
public final class CheckIns {
    private CheckIns() {}

    /** The daily check-in time: the care plan's setting, else the first pack's "daily HH:MM". */
    public static LocalTime dailyTime(CarePlan plan) {
        if (plan.settings.checkinTime != null) return plan.settings.checkinTime;
        for (Pack p : plan.packs) if (p.askTime != null) return p.askTime;
        return null;
    }

    public static boolean doneToday(Context ctx) {
        return LocalDate.now().equals(Prefs.get(ctx).checkInDoneDate());
    }

    /** The care team or the server asked for answers now (a push or a checkin_request message). */
    public static void markRequested(Context ctx) {
        Prefs.get(ctx).setPendingCheckInTrigger(CheckInResponse.TRIGGER_CARE_TEAM);
    }

    /** The trigger the next answers are sent with. */
    public static String trigger(Context ctx) {
        String t = Prefs.get(ctx).pendingCheckInTrigger();
        return t == null ? CheckInResponse.TRIGGER_PATIENT : t;
    }

    /**
     * Saves one response per pack to the outbox, runs the safety rules on the answers and recent readings, and
     * starts a send. Returns the matching rules, most urgent first. Blocking.
     */
    public static List<SafetyRule> submit(Context ctx, Answers answers) {
        Context app = ctx.getApplicationContext();
        LocalStore store = LocalStore.get(app);
        CarePlan plan = store.carePlan();
        if (plan == null) return Collections.emptyList();
        String trigger = trigger(app);
        Instant now = Instant.now();
        int queued = 0;
        for (Pack pack : plan.packs) {
            boolean any = false;
            for (Question q : pack.questions) if (answers.has(q.id)) any = true;
            if (!any) continue;
            try {
                String id = ClientIds.random();
                store.enqueue(Outbox.RESPONSE, id, CheckInResponse.item(id, pack, now, trigger, answers));
                queued++;
            } catch (JSONException e) {
                Log.w(Config.TAG, "response not saved: bad shape");
            }
        }
        Prefs prefs = Prefs.get(app);
        prefs.setCheckInDoneDate(LocalDate.now());
        prefs.setPendingCheckInTrigger(null);
        Notifications.cancel(app, Config.NOTIF_CHECKIN);
        Alarms.rescheduleCheckIn(app);
        Log.i(Config.TAG, "check-in saved: " + queued + " responses, trigger " + trigger);
        WorkScheduler.syncNow(app, WorkScheduler.REASON_ACTION, false, false);
        List<SafetyRule> hits = Safety.check(plan, Safety.recentFacts(store, now), answers.facts());
        Safety.saveAnswers(store, answers.facts(), now);   // a reading that comes next is checked with these
        return hits;
    }
}
