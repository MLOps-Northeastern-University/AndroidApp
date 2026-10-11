package com.careloop.patient.health;

import android.app.ActivityManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.health.connect.datatypes.HeartRateRecord;
import android.health.connect.datatypes.StepsRecord;
import android.util.Log;

import com.careloop.patient.Config;
import com.careloop.patient.core.DataQuality;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

/** Gathers the inputs for core.DataQuality on the phone. Blocking: run on CareLoopApp.io. */
public final class DataQualityProbe {
    private static final Duration LOOKBACK = Duration.ofHours(7 * 24);

    private final Context app;
    private final HealthConnectGateway gateway;
    private Instant lastWatchRecord;
    private String lastWatchPackage;

    public DataQualityProbe(Context ctx) {
        this.app = ctx.getApplicationContext();
        this.gateway = new HealthConnectGateway(app);
    }

    public List<String> run(Context ctx) {
        DataQuality.Inputs in = new DataQuality.Inputs();
        in.now = Instant.now();
        in.hcAvailable = gateway.isAvailable();
        in.stepsGranted = app.checkSelfPermission(HealthPerms.READ_STEPS) == PackageManager.PERMISSION_GRANTED;
        in.backgroundGranted = app.checkSelfPermission(HealthPerms.READ_IN_BACKGROUND) == PackageManager.PERMISSION_GRANTED;
        ActivityManager am = app.getSystemService(ActivityManager.class);
        in.backgroundRestricted = am != null && am.isBackgroundRestricted();
        if (in.hcAvailable) {
            Instant since = in.now.minus(LOOKBACK);
            try {
                lastWatchRecord = gateway.latestRecordTime(HeartRateRecord.class, HealthPerms.READ_HEART_RATE, since);
                lastWatchPackage = gateway.latestRecordOrigin(HeartRateRecord.class, HealthPerms.READ_HEART_RATE, since);
                Instant steps = gateway.latestRecordTime(StepsRecord.class, HealthPerms.READ_STEPS, since);
                in.lastWatchRecord = lastWatchRecord;
                in.lastAnyRecord = steps == null ? lastWatchRecord
                        : (lastWatchRecord == null || steps.isAfter(lastWatchRecord) ? steps : lastWatchRecord);
            } catch (HealthReadException | SecurityException e) {
                Log.w(Config.TAG, "data check read failed: " + e.getClass().getSimpleName());
            }
        }
        return DataQuality.findProblems(in);
    }

    /** Time of the newest heart-rate record found by the last run(), or null. */
    public Instant lastWatchRecord() { return lastWatchRecord; }

    /** Package of the newest heart-rate record found by the last run(), or null. */
    public String lastWatchPackage() { return lastWatchPackage; }

    /** Friendly name of the newest heart-rate source found by the last run(), or null. */
    public String lastWatchSourceName() {
        return lastWatchPackage == null ? null : SourceNames.friendly(app, lastWatchPackage);
    }
}
