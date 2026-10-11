package com.careloop.patient.privacy;

import android.content.Context;
import android.os.Looper;
import android.util.Log;

import androidx.work.WorkManager;

import com.careloop.patient.Config;
import com.careloop.patient.Prefs;
import com.careloop.patient.crypto.VaultCipher;
import com.careloop.patient.data.AppDatabase;
import com.careloop.patient.data.CarePlan;
import com.careloop.patient.data.RecoveryRepository;
import com.careloop.patient.health.HealthPerms;
import com.careloop.patient.net.ApiProvider;
import com.careloop.patient.notify.Notifications;
import com.careloop.patient.reminders.ReminderScheduler;
import com.careloop.patient.widget.WidgetUpdater;

public final class VaultShredder {
    private VaultShredder() {}

    public static synchronized void shred(Context ctx, String reason) {
        if (Looper.myLooper() == Looper.getMainLooper()) throw new IllegalStateException("shred on main thread");
        Context app = ctx.getApplicationContext();
        Prefs prefs = Prefs.get(app);
        if (prefs.isShredDone()) return;

        // 1. Stop all recurring work (not WORK_SHRED: this may be running inside it).
        WorkManager wm = WorkManager.getInstance(app);
        wm.cancelUniqueWork(Config.WORK_HOURLY);
        wm.cancelUniqueWork(Config.WORK_EVENING);
        wm.cancelUniqueWork(Config.WORK_UPLOAD);

        // 2. Best-effort server close. Needs the token, so read it before the key is destroyed.
        try {
            CarePlan plan = RecoveryRepository.get(app).getCarePlanSync();
            if (plan != null) ApiProvider.get(app).closeEnrollment(plan.enrollmentId, plan.token, reason);
        } catch (Exception e) {
            Log.w(Config.TAG, "close call failed; server TTL deletes anyway: " + e.getClass().getSimpleName());
        }

        // 3. Crypto-shred, then delete the files.
        ReminderScheduler.cancelAll(app);
        try { VaultCipher.destroyKey(); } catch (Exception e) { Log.e(Config.TAG, "key delete failed"); }
        AppDatabase.closeAndDelete(app);
        Notifications.cancelAll(app);
        prefs.clearAllAndMarkShredded(reason);
        WidgetUpdater.updateAll(app);   // shows "Monitoring ended"

        // 4. Ask Android to drop our Health Connect access. Takes effect when the process ends.
        try {
            app.revokeSelfPermissionsOnKill(HealthPerms.allRead());
        } catch (Exception e) {
            Log.w(Config.TAG, "permission revoke request failed");
        }
    }
}
