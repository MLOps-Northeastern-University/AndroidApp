package com.mednova.patient.reminders;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

import com.mednova.patient.Config;
import com.mednova.patient.MednovaApp;

/** Re-creates reminders after a restart or a clock or time zone change. System broadcasts only. */
public class BootReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        String a = intent.getAction();
        if (!Intent.ACTION_BOOT_COMPLETED.equals(a) && !Intent.ACTION_TIME_CHANGED.equals(a)
                && !Intent.ACTION_TIMEZONE_CHANGED.equals(a)) {
            return;
        }
        Context app = context.getApplicationContext();
        PendingResult pending = goAsync();
        MednovaApp.io(() -> {
            try {
                ReminderScheduler.scheduleNext48h(app);
            } catch (RuntimeException e) {
                Log.w(Config.TAG, "reminder reschedule failed: " + e.getClass().getSimpleName());
            } finally {
                pending.finish();
            }
        });
    }
}
