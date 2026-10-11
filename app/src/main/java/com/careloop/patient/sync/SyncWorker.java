package com.careloop.patient.sync;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import com.careloop.patient.Config;

/** Runs SyncEngine and turns its outcome into WorkManager's retry rules. */
public final class SyncWorker extends Worker {
    public SyncWorker(@NonNull Context ctx, @NonNull WorkerParameters params) { super(ctx, params); }

    @NonNull
    @Override
    public Result doWork() {
        SyncEngine.Options o = new SyncEngine.Options();
        o.reason = getInputData().getString(WorkScheduler.IN_REASON);
        o.models = getInputData().getBoolean(WorkScheduler.IN_MODELS, false);
        o.labs = getInputData().getBoolean(WorkScheduler.IN_LABS, false);
        boolean constrained = getInputData().getBoolean(WorkScheduler.IN_CONSTRAINED, false);
        SyncEngine.Report r;
        try {
            r = SyncEngine.run(getApplicationContext(), o);
        } catch (RuntimeException e) {
            // A failed worker also fails the syncs queued behind it. Log the kind only, and let the next
            // trigger try again.
            Log.w(Config.TAG, "sync failed: " + e.getClass().getSimpleName());
            return Result.success();
        }
        switch (r.outcome) {
            case SyncEngine.RETRY:
                if (constrained) return Result.retry();
                WorkScheduler.sendWhenOnline(getApplicationContext(), 0);
                return Result.success();
            case SyncEngine.WAIT:
                WorkScheduler.sendWhenOnline(getApplicationContext(), Math.max(1, r.retryAfterSeconds));
                return Result.success();
            default:
                return Result.success();
        }
    }
}
