package com.careloop.patient.sync;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import com.careloop.patient.Config;
import com.careloop.patient.privacy.VaultShredder;
import com.careloop.patient.privacy.WindowGuard;

import java.time.LocalDate;

public class ShredWorker extends Worker {
    public ShredWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    @NonNull
    @Override
    public Result doWork() {
        Context ctx = getApplicationContext();
        if (WindowGuard.isExpired(ctx, LocalDate.now())) {
            VaultShredder.shred(ctx, Config.REASON_WINDOW_ENDED);
        } else {
            // The clock or time zone changed: schedule again for the real shred date.
            WorkScheduler.scheduleShred(ctx);
        }
        return Result.success();
    }
}
