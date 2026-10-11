package com.careloop.patient.sync;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

/** Every 15 minutes: Health Connect, the model, and the safety rules, with no network. */
public final class LocalWorker extends Worker {
    public LocalWorker(@NonNull Context ctx, @NonNull WorkerParameters params) { super(ctx, params); }

    @NonNull
    @Override
    public Result doWork() {
        SyncEngine.runLocal(getApplicationContext());
        return Result.success();
    }
}
