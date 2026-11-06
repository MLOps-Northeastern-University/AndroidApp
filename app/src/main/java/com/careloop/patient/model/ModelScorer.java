package com.careloop.patient.model;

import android.content.Context;
import android.util.Log;

import com.careloop.patient.Config;
import com.careloop.patient.Prefs;
import com.careloop.patient.core.model.Features;
import com.careloop.patient.core.model.ModelAssignment;
import com.careloop.patient.core.model.ModelBodies;
import com.careloop.patient.core.model.NudgePolicy;
import com.careloop.patient.core.pack.Nudge;
import com.careloop.patient.core.pack.Pack;
import com.careloop.patient.core.plan.CarePlan;
import com.careloop.patient.core.reading.ClientIds;
import com.careloop.patient.core.reading.Metric;
import com.careloop.patient.core.reading.Reading;
import com.careloop.patient.core.sync.Outbox;
import com.careloop.patient.data.LocalStore;
import com.careloop.patient.data.ModelRow;
import com.careloop.patient.health.HealthConnectGateway;
import com.careloop.patient.health.ReadingsCollector;
import com.careloop.patient.notify.Notifications;
import com.careloop.patient.watch.WatchChunks;

import org.json.JSONException;
import org.json.JSONObject;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Runs each pack's active model on the newest readings, nudges the patient when the output is over the
 * model's threshold (at most once every 2 hours), and queues the prediction with its model id. Works with no
 * network. The patient never sees the score itself.
 */
public final class ModelScorer {
    private ModelScorer() {}

    /** The longest window any feature looks back (minutes_since_meal caps at 12 hours). */
    private static final Duration LOOKBACK = Duration.ofHours(12);
    /** How far back the unsettled buckets are read: the 60-minute inputs, and the bucket in progress. */
    private static final Duration FRESH_WINDOW = Duration.ofMinutes(75);

    /** Blocking. Returns how many predictions were queued. */
    public static int score(Context ctx, CarePlan plan, LocalStore store, Instant now) {
        Context app = ctx.getApplicationContext();
        LoadGuard.recover(app, store);
        List<Reading> recent = null;
        Map<Instant, double[]> wristByEnd = new HashMap<>();   // the wrist features, read once per window end
        Set<String> noSource = new HashSet<>();
        int queued = 0;
        for (Pack pack : plan.packs) {
            if (pack.modelFamily == null) continue;
            ModelRow active = store.dao().modelWithStatus(pack.id, ModelRow.ACTIVE);
            if (active == null || active.filePath == null) continue;
            ModelAssignment a;
            try {
                a = ModelAssignment.parse(new JSONObject(active.assignment));
            } catch (JSONException e) {
                continue;
            }
            if (recent == null) recent = withNewest(app, plan, store.readingsSince(now.minus(LOOKBACK)), now, noSource);
            // A pack that asks about one hour is scored on the last full hour (13:00 to 14:00 at 14:20), the
            // hour its check-in asks about, so the Backend can match the two. Other packs score the last 60 minutes.
            Instant hourStart = pack.asksAboutOneHour() ? Pack.lastFullHour(now) : null;
            Instant until = hourStart != null ? hourStart.plus(Duration.ofHours(1)) : now;
            double[] wrist = null;
            if (Features.needsWrist(a.inputs)) {
                if (!wristByEnd.containsKey(until)) wristByEnd.put(until, WatchChunks.lastHourFeatures(app, until));
                wrist = wristByEnd.get(until);
            }
            float[] inputs = Features.compute(a.inputs, recent, until, noSource, wrist);
            if (inputs == null) continue;   // a required input is missing: do not guess
            long t0 = System.nanoTime();
            float[] output = ModelRuntime.run(app, active, inputs);
            long latencyMs = (System.nanoTime() - t0) / 1_000_000L;
            if (output == null) continue;
            Prefs prefs = Prefs.get(app);
            Instant last = prefs.lastNudgeMs() == 0 ? null : Instant.ofEpochMilli(prefs.lastNudgeMs());
            boolean nudge = NudgePolicy.shouldNudge(output, a.nudgeAbove, last, now);
            Nudge text = pack.nudges.get(a.outputName);
            if (nudge && text != null) {
                Notifications.showNudge(app, text);
                prefs.setLastNudgeMs(now.toEpochMilli());
            } else {
                nudge = false;
            }
            try {
                String id = ClientIds.random();
                store.enqueue(Outbox.PREDICTION, id,
                        ModelBodies.prediction(id, a.modelId, pack.id, now, hourStart, inputs, output, nudge, latencyMs));
                queued++;
            } catch (JSONException ignored) {
                // Not sendable; the next run makes a new one.
            }
        }
        if (queued > 0) Log.i(Config.TAG, "model ran: " + queued + " predictions queued");
        return queued;
    }

    /**
     * The saved readings plus the heart rate and steps buckets that have not settled yet, read now, so the
     * 60-minute inputs cover the full hour. Fills {@code noSource} with steps when Health Connect cannot read
     * them and none were saved either (a demo replay saves them without Health Connect).
     */
    private static List<Reading> withNewest(Context app, CarePlan plan, List<Reading> saved, Instant now,
                                            Set<String> noSource) {
        ReadingsCollector.Result live = new ReadingsCollector(new HealthConnectGateway(app))
                .collectForModel(plan.metrics(), now.minus(FRESH_WINDOW), now);
        Map<String, Reading> byId = new LinkedHashMap<>();
        for (Reading r : saved) byId.put(r.clientId, r);
        for (Reading r : live.readings) byId.put(r.clientId, r);   // the same bucket, with what came in since
        boolean savedSteps = false;
        for (Reading r : saved) if (Metric.STEPS.equals(r.metric)) savedSteps = true;
        if (!savedSteps && !live.readable.contains(Metric.STEPS)) noSource.add(Metric.STEPS);
        return new ArrayList<>(byId.values());
    }
}
