package com.careloop.patient.sync;

import android.content.Context;

import androidx.work.BackoffPolicy;
import androidx.work.Constraints;
import androidx.work.Data;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.ExistingWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;

import com.careloop.patient.Config;
import com.careloop.patient.Prefs;
import com.careloop.patient.core.plan.PlanSettings;

import java.util.concurrent.TimeUnit;

/**
 * One sync worker, four triggers: the periodic timer, a patient action, a push, and opening the app. The timer
 * has no network constraint, so Health Connect reads and the model still run offline. Anything that could not
 * be sent waits in a network-constrained retry with exponential backoff from 30 seconds.
 */
public final class WorkScheduler {
    private WorkScheduler() {}

    public static final String REASON_PERIODIC = "periodic";
    public static final String REASON_ACTION = "action";
    public static final String REASON_PUSH = "push";
    public static final String REASON_OPEN = "open";
    public static final String REASON_MANUAL = "manual";

    static final String IN_REASON = "reason";
    static final String IN_MODELS = "models";
    static final String IN_LABS = "labs";
    static final String IN_CONSTRAINED = "constrained";

    /** The architecture runs the model on new readings every 15 minutes, between syncs. */
    static final int LOCAL_RUN_MINUTES = 15;

    /**
     * Keeps the periodic sync at the care plan's interval (at least 15 minutes), and, when that is longer than
     * 15 minutes, a 15-minute local run (Health Connect, model, safety rules) with no network.
     */
    public static void ensurePeriodic(Context ctx) {
        int minutes = Math.max(PlanSettings.MIN_SYNC_MINUTES, Prefs.get(ctx).syncIntervalMinutes());
        WorkManager wm = WorkManager.getInstance(ctx);
        if (minutes > LOCAL_RUN_MINUTES) {
            PeriodicWorkRequest local = new PeriodicWorkRequest.Builder(LocalWorker.class, LOCAL_RUN_MINUTES, TimeUnit.MINUTES)
                    .addTag(Config.WORK_TAG)
                    .build();
            wm.enqueueUniquePeriodicWork(Config.WORK_LOCAL_RUN, ExistingPeriodicWorkPolicy.KEEP, local);
        } else {
            wm.cancelUniqueWork(Config.WORK_LOCAL_RUN);
        }
        PeriodicWorkRequest req = new PeriodicWorkRequest.Builder(SyncWorker.class, minutes, TimeUnit.MINUTES)
                .setInputData(new Data.Builder().putString(IN_REASON, REASON_PERIODIC).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, Config.BACKOFF_SECONDS, TimeUnit.SECONDS)
                .addTag(Config.WORK_TAG)
                .build();
        wm.enqueueUniquePeriodicWork(Config.WORK_PERIODIC_SYNC, ExistingPeriodicWorkPolicy.UPDATE, req);
    }

    /** Runs a sync soon. A request while one is running waits for it, so nothing new is missed. */
    public static void syncNow(Context ctx, String reason, boolean models, boolean labs) {
        OneTimeWorkRequest req = new OneTimeWorkRequest.Builder(SyncWorker.class)
                .setInputData(new Data.Builder().putString(IN_REASON, reason).putBoolean(IN_MODELS, models)
                        .putBoolean(IN_LABS, labs).build())
                .addTag(Config.WORK_TAG)
                .build();
        WorkManager.getInstance(ctx).enqueueUniqueWork(Config.WORK_SYNC_NOW, ExistingWorkPolicy.APPEND_OR_REPLACE, req);
    }

    /** After a network error, 500, or 503: try again when there is a network, backing off from 30 seconds. */
    static void sendWhenOnline(Context ctx, long delaySeconds) {
        OneTimeWorkRequest.Builder b = new OneTimeWorkRequest.Builder(SyncWorker.class)
                .setInputData(new Data.Builder().putString(IN_REASON, REASON_ACTION).putBoolean(IN_CONSTRAINED, true).build())
                .setConstraints(new Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, Config.BACKOFF_SECONDS, TimeUnit.SECONDS)
                .addTag(Config.WORK_TAG);
        if (delaySeconds > 0) b.setInitialDelay(delaySeconds, TimeUnit.SECONDS);
        WorkManager.getInstance(ctx).enqueueUniqueWork(Config.WORK_SEND_WHEN_ONLINE,
                delaySeconds > 0 ? ExistingWorkPolicy.REPLACE : ExistingWorkPolicy.KEEP, b.build());
    }

    /** Stop sharing failed: try the call once more when there is a network. Survives the clean-up. */
    public static void stopRetry(Context ctx) {
        OneTimeWorkRequest req = new OneTimeWorkRequest.Builder(StopRetryWorker.class)
                .setConstraints(new Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .addTag(Config.WORK_STOP_RETRY)
                .build();
        WorkManager.getInstance(ctx).enqueueUniqueWork(Config.WORK_STOP_RETRY, ExistingWorkPolicy.REPLACE, req);
    }
}
