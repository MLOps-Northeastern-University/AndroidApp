package com.careloop.patient.privacy;

import android.content.Context;
import android.os.Looper;
import android.util.Log;

import androidx.work.WorkManager;

import com.careloop.patient.Config;
import com.careloop.patient.Prefs;
import com.careloop.patient.crypto.TokenStore;
import com.careloop.patient.crypto.VaultCipher;
import com.careloop.patient.data.AppDatabase;
import com.careloop.patient.data.LocalStore;
import com.careloop.patient.health.HealthPerms;
import com.careloop.patient.net.PatientAuth;
import com.careloop.patient.notify.Notifications;
import com.careloop.patient.sync.SyncEngine;
import com.careloop.patient.watch.WatchLink;

import java.io.File;

/**
 * Deletes everything the app holds about the patient, and the Firebase sign-in. Used for Stop sharing, for the end
 * of monitoring (the window passed, an enrollment_ended push, or ENROLLMENT_ENDED), for a sign-in the API no
 * longer accepts (401, or 403 NOT_ENROLLED), and when the patient says the care team shown after enroll is not
 * theirs.
 */
public final class Cleanup {
    private Cleanup() {}

    /**
     * Holds the sync engine's lock, so no sync, local run, or model switch can write after the database is
     * deleted (which would leave an empty database file behind). The lock is reentrant: a sync that ends
     * monitoring calls this from inside its own run.
     */
    public static void run(Context ctx, String reason) {
        synchronized (SyncEngine.class) {
            runLocked(ctx, reason);
        }
    }

    private static void runLocked(Context ctx, String reason) {
        if (Looper.myLooper() == Looper.getMainLooper()) throw new IllegalStateException("cleanup on main thread");
        Context app = ctx.getApplicationContext();

        // 1. Stop the sync work (not the stop-sharing retry, which has its own tag) and every alarm.
        WorkManager.getInstance(app).cancelAllWorkByTag(Config.WORK_TAG);
        CleanupHooks.beforeDelete(app);
        Notifications.cancelAll(app);

        // 2. At a real end (not a sign-in to redo), keep a few totals the patient can look back at (EndSummary).
        //    Then crypto-shred: without the key, nothing sealed can be read again. Then delete the files.
        if (!Prefs.ENDED_SIGNED_OUT.equals(reason) && !Prefs.FORGOT_CODE.equals(reason)) EndSummary.capture(app);
        try {
            VaultCipher.destroyKey();
        } catch (RuntimeException e) {
            Log.e(Config.TAG, "key delete failed");
        }
        TokenStore.clear(app);
        PatientAuth.signOut(app);   // the Firebase user is deleted, so no new token for it can be made
        AppDatabase.closeAndDelete(app);
        LocalStore.get(app).reset();
        deleteTree(new File(app.getFilesDir(), "models"));
        deleteTree(new File(app.getFilesDir(), "watch"));   // sealed wrist movement chunks not sent yet
        WatchLink.stop(app);                                 // the watch stops and deletes its own copies
        deleteTree(app.getCacheDir());
        app.getCacheDir().mkdirs();

        Prefs prefs = Prefs.get(app);
        if (Prefs.ENDED_SIGNED_OUT.equals(reason) || Prefs.FORGOT_CODE.equals(reason)) {
            prefs.clearForReenroll(reason);   // the patient can enter a code again
            Log.i(Config.TAG, "enrollment removed: local data deleted");
            return;
        }
        prefs.clearAllAndMarkEnded(reason);

        // 3. Ask Android to drop our Health Connect access. It takes effect when the process ends.
        try {
            app.revokeSelfPermissionsOnKill(HealthPerms.allDeclared());
        } catch (RuntimeException e) {
            Log.w(Config.TAG, "permission revoke request failed");
        }
        Log.i(Config.TAG, "monitoring ended: local data deleted");
    }

    private static void deleteTree(File f) {
        if (f == null || !f.exists()) return;
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) deleteTree(k);
        if (!f.delete()) Log.w(Config.TAG, "could not delete a file");
    }
}
