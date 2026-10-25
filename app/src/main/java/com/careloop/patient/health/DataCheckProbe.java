package com.careloop.patient.health;

import android.app.ActivityManager;
import android.content.Context;

import com.careloop.patient.core.plan.CarePlan;
import com.careloop.patient.core.reading.DataCheck;
import com.careloop.patient.core.reading.Reading;
import com.careloop.patient.data.LocalStore;
import com.careloop.patient.watch.WatchChunks;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** Gathers the inputs for core DataCheck on the phone, and from the watch. Blocking: run off the main thread. */
public final class DataCheckProbe {
    private DataCheckProbe() {}

    public static List<DataCheck.Problem> run(Context ctx, CarePlan plan) {
        Context app = ctx.getApplicationContext();
        HealthConnectGateway hc = new HealthConnectGateway(app);
        DataCheck.Inputs in = new DataCheck.Inputs();
        in.now = Instant.now();
        in.hcAvailable = hc.isAvailable();
        in.packMetrics = plan.metrics();
        List<String> granted = new ArrayList<>();
        for (String m : plan.metrics()) if (hc.hasPermission(HealthPerms.forMetric(m))) granted.add(m);
        in.granted = granted;
        in.backgroundGranted = hc.hasPermission(HealthPerms.READ_IN_BACKGROUND);
        ActivityManager am = app.getSystemService(ActivityManager.class);
        in.backgroundRestricted = am != null && am.isBackgroundRestricted();
        Instant newest = null;
        for (Reading r : LocalStore.get(app).readingsSince(in.now.minus(Duration.ofDays(2)))) {
            if (!DataCheck.WEARABLE.contains(r.metric) || Reading.ENTRY_MANUAL.equals(r.entry())) continue;
            if (newest == null || r.time.isAfter(newest)) newest = r.time;
        }
        in.lastWearableReading = newest;
        in.watchWanted = plan.wantsWatch();
        if (in.watchWanted) {
            // Expect data only after the watch has recorded for a while today.
            java.time.LocalTime t = java.time.LocalTime.now();
            in.watchRecordingNow = plan.settings.watch.recordsAt(t)
                    && plan.settings.watch.recordsAt(t.minus(DataCheck.WATCH_MOVEMENT_SILENT_AFTER));
            in.lastWatchChunk = WatchChunks.lastChunkEnd(app);
        }
        return DataCheck.find(in);
    }
}
