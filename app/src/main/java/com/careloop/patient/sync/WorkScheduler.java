package com.careloop.patient.sync;

import android.content.Context;

import androidx.work.BackoffPolicy;
import androidx.work.Constraints;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.ExistingWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;

import com.careloop.patient.Config;
import com.careloop.patient.core.RecoveryWindow;
import com.careloop.patient.privacy.WindowGuard;

import java.time.Duration;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.concurrent.TimeUnit;

public final class WorkScheduler {
    private WorkScheduler() {}

    public static void scheduleAll(Context ctx) {
        Context app = ctx.getApplicationContext();
        WorkManager wm = WorkManager.getInstance(app);
        Constraints batteryOk = new Constraints.Builder().setRequiresBatteryNotLow(true).build();

        PeriodicWorkRequest hourly = new PeriodicWorkRequest.Builder(HourlySyncWorker.class, 1, TimeUnit.HOURS)
                .setConstraints(batteryOk).addTag(Config.WORK_TAG).build();
        wm.enqueueUniquePeriodicWork(Config.WORK_HOURLY, ExistingPeriodicWorkPolicy.KEEP, hourly);

        PeriodicWorkRequest evening = new PeriodicWorkRequest.Builder(EveningNudgeWorker.class, 24, TimeUnit.HOURS)
                .setInitialDelay(millisUntilNext(LocalTime.of(Config.EVENING_NUDGE_HOUR, Config.EVENING_NUDGE_MINUTE)),
                        TimeUnit.MILLISECONDS)
                .addTag(Config.WORK_TAG).build();
        wm.enqueueUniquePeriodicWork(Config.WORK_EVENING, ExistingPeriodicWorkPolicy.KEEP, evening);

        scheduleShred(app);
    }

    public static void scheduleShred(Context ctx) {
        RecoveryWindow w = WindowGuard.window(ctx);
        if (w == null) return;
        ZonedDateTime at = w.shredDate().atTime(Config.SHRED_HOUR, Config.SHRED_MINUTE).atZone(ZoneId.systemDefault());
        long delay = Math.max(0L, at.toInstant().toEpochMilli() - System.currentTimeMillis());
        OneTimeWorkRequest shred = new OneTimeWorkRequest.Builder(ShredWorker.class)
                .setInitialDelay(delay, TimeUnit.MILLISECONDS).addTag(Config.WORK_TAG).build();
        WorkManager.getInstance(ctx.getApplicationContext())
                .enqueueUniqueWork(Config.WORK_SHRED, ExistingWorkPolicy.REPLACE, shred);
    }

    public static void enqueueUpload(Context ctx) {
        Constraints net = new Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build();
        OneTimeWorkRequest up = new OneTimeWorkRequest.Builder(UploadWorker.class)
                .setConstraints(net)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .addTag(Config.WORK_TAG).build();
        WorkManager.getInstance(ctx.getApplicationContext())
                .enqueueUniqueWork(Config.WORK_UPLOAD, ExistingWorkPolicy.KEEP, up);
    }

    static long millisUntilNext(LocalTime t) {
        ZonedDateTime now = ZonedDateTime.now();
        ZonedDateTime next = now.with(t);
        if (!next.isAfter(now)) next = next.plusDays(1);
        return Duration.between(now, next).toMillis();
    }
}
