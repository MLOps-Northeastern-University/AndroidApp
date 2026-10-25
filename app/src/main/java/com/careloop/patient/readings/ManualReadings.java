package com.careloop.patient.readings;

import android.content.Context;
import android.util.Log;

import com.careloop.patient.Config;
import com.careloop.patient.core.pack.SafetyRule;
import com.careloop.patient.core.plan.CarePlan;
import com.careloop.patient.core.reading.ClientIds;
import com.careloop.patient.core.reading.Metric;
import com.careloop.patient.core.reading.Reading;
import com.careloop.patient.data.LocalStore;
import com.careloop.patient.model.ModelScorer;
import com.careloop.patient.safety.Safety;
import com.careloop.patient.sync.SyncEngine;
import com.careloop.patient.sync.WorkScheduler;

import java.time.Instant;
import java.util.Collections;
import java.util.List;

/** A reading the patient typed in: saved, queued with "entry": "manual", and checked by the safety rules. */
public final class ManualReadings {
    private ManualReadings() {}

    /** The kinds a patient can type in, in the order the screen offers them. */
    public static final List<String> KINDS = Collections.unmodifiableList(
            java.util.Arrays.asList(Metric.BLOOD_GLUCOSE, Metric.BLOOD_PRESSURE, Metric.WEIGHT));

    /** True when the plan asks for something a patient can type in. The Parkinson's pack asks for none. */
    public static boolean offered(CarePlan plan) {
        if (plan == null) return false;
        for (String k : KINDS) if (plan.metrics().contains(k)) return true;
        return false;
    }

    /**
     * Blocking. Saves and queues the reading, then returns the matching safety rules, most urgent first. Call
     * {@link #scoreAndSend} next: it is kept apart so a model that is slow to load never holds up the help screen.
     */
    public static List<SafetyRule> save(Context ctx, Reading r) {
        Context app = ctx.getApplicationContext();
        LocalStore store = LocalStore.get(app);
        CarePlan plan = store.carePlan();
        SyncEngine.queueReadings(store, Collections.singletonList(r));
        Log.i(Config.TAG, "manual reading saved: " + r.metric);
        if (plan == null) return Collections.emptyList();
        return Safety.check(plan, Safety.recentFacts(store, Instant.now()), r.facts());
    }

    /** Blocking. Typed readings are scored at once, then sent. */
    public static void scoreAndSend(Context ctx) {
        Context app = ctx.getApplicationContext();
        LocalStore store = LocalStore.get(app);
        CarePlan plan = store.carePlan();
        if (plan != null) ModelScorer.score(app, plan, store, Instant.now());
        WorkScheduler.syncNow(app, WorkScheduler.REASON_ACTION, false, false);
    }

    public static Reading glucose(Instant at, double mgDl, String meal) {
        return Reading.point(ClientIds.random(), com.careloop.patient.core.reading.Metric.BLOOD_GLUCOSE, at, mgDl, meal,
                null, Reading.ENTRY_MANUAL);
    }

    public static Reading bloodPressure(Instant at, int systolic, int diastolic) {
        return Reading.bloodPressure(ClientIds.random(), at, systolic, diastolic, null, Reading.ENTRY_MANUAL);
    }

    public static Reading weight(Instant at, double kg) {
        return Reading.point(ClientIds.random(), com.careloop.patient.core.reading.Metric.WEIGHT, at, kg, null, null,
                Reading.ENTRY_MANUAL);
    }
}
