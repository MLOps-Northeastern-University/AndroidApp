package com.careloop.patient.sync;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import com.careloop.patient.Config;

public class HourlySyncWorker extends Worker {
    public HourlySyncWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    @NonNull
    @Override
    public Result doWork() {
        try {
            SyncCoordinator.get().run(getApplicationContext(), false);
        } catch (Exception e) {
            Log.w(Config.TAG, "hourly sync failed: " + e.getClass().getSimpleName());
        }
        return Result.success();
    }
}
