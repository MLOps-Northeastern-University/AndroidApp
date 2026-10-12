package com.careloop.patient;

import android.app.Application;

import androidx.test.runner.AndroidJUnitRunner;
import androidx.work.Configuration;
import androidx.work.WorkManager;
import androidx.work.testing.SynchronousExecutor;
import androidx.work.testing.WorkManagerTestInitHelper;

import java.util.concurrent.ExecutionException;

/**
 * Runs the instrumented tests with the app's background jobs held still.
 *
 * <p>The app queues its own syncs: the periodic sync when it starts and a sync when MainActivity opens. With
 * a real WorkManager those jobs start while a test is setting up its patient and race it on the same store.
 * The tests call SyncEngine directly, so here WorkManager gets a test instance whose jobs are kept but never
 * started: its worker executor drops every task.
 */
public class CareLoopTestRunner extends AndroidJUnitRunner {
    @Override
    public void callApplicationOnCreate(Application app) {
        try {
            // Jobs saved by an earlier run were already rescheduled when the real WorkManager started.
            WorkManager.getInstance(app).cancelAllWork().getResult().get();
        } catch (ExecutionException | InterruptedException e) {
            throw new IllegalStateException("could not cancel the saved jobs", e);
        }
        Configuration config = new Configuration.Builder()
                .setExecutor(task -> { })
                .setTaskExecutor(new SynchronousExecutor())
                .build();
        WorkManagerTestInitHelper.initializeTestWorkManager(app, config,
                WorkManagerTestInitHelper.ExecutorsMode.PRESERVE_EXECUTORS);
        super.callApplicationOnCreate(app);
    }
}
