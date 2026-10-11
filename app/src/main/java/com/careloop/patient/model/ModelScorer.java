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
import com.careloop.patient.core.reading.Reading;
import com.careloop.patient.core.sync.Outbox;
import com.careloop.patient.data.LocalStore;
import com.careloop.patient.data.ModelRow;
import com.careloop.patient.notify.Notifications;

import org.json.JSONException;
import org.json.JSONObject;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * Runs each pack's active model on the newest readings, nudges the patient when the output is over the
 * model's threshold (at most once every 2 hours), and queues the prediction with its model id. Works with no
 * network. The patient never sees the score itself.
 */
public final class ModelScorer {
    private ModelScorer() {}

    /** The longest window any feature looks back (minutes_since_meal caps at 12 hours). */
    private static final Duration LOOKBACK = Duration.ofHours(12);

    /** Blocking. Returns how many predictions were queued. */
    public static int score(Context ctx, CarePlan plan, LocalStore store, Instant now) {
        Context app = ctx.getApplicationContext();
        LoadGuard.recover(app, store);
        List<Reading> recent = null;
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
            if (recent == null) recent = store.readingsSince(now.minus(LOOKBACK));
            float[] inputs = Features.compute(a.inputs, recent, now);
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
                        ModelBodies.prediction(id, a.modelId, pack.id, now, inputs, output, nudge, latencyMs));
                queued++;
            } catch (JSONException ignored) {
                // Not sendable; the next run makes a new one.
            }
        }
        if (queued > 0) Log.i(Config.TAG, "model ran: " + queued + " predictions queued");
        return queued;
    }
}
