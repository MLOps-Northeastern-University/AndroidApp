package com.mednova.patient;

import android.app.Application;
import android.os.Handler;
import android.os.Looper;

import com.mednova.patient.notify.Notifications;
import com.mednova.patient.reminders.ReminderScheduler;
import com.mednova.patient.sync.WorkScheduler;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MednovaApp extends Application {

    private static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> new Thread(r, "io"));
    private static final ExecutorService DB = Executors.newSingleThreadExecutor(r -> new Thread(r, "db"));
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    @Override
    public void onCreate() {
        super.onCreate();
        Notifications.createChannels(this);
        Prefs p = Prefs.get(this);
        if (p.hasEnrollment() && p.isOnboardingDone() && !p.isShredDone()) {
            WorkScheduler.scheduleAll(this);   // KEEP policies make this idempotent
            io(() -> ReminderScheduler.scheduleNext48h(this));
        }
    }

    public static void io(Runnable r) { IO.execute(r); }
    public static void db(Runnable r) { DB.execute(r); }
    public static void main(Runnable r) { MAIN.post(r); }
}
