package com.careloop.patient.model;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import com.careloop.patient.Config;
import com.careloop.patient.core.model.ModelBodies;
import com.careloop.patient.core.model.ModelChecks;
import com.careloop.patient.data.LocalStore;
import com.careloop.patient.data.ModelRow;
import com.careloop.patient.data.StoreDao;

import java.io.File;

/**
 * A model file can crash the process inside the native runtime (for example an illegal instruction on an
 * emulator), which Java cannot catch. The id is written to disk before each load and run and cleared after;
 * if it is still there on the next start, that version is marked failed and never loaded again, and the
 * previous version becomes active.
 */
final class LoadGuard {
    private LoadGuard() {}

    private static final String FILE = "careloop_model_guard";
    private static final String K_ID = "loading";

    private static SharedPreferences sp(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    @SuppressLint("ApplySharedPref")   // must be on disk before native code runs
    static void begin(Context ctx, String modelId) { sp(ctx).edit().putString(K_ID, modelId).commit(); }

    @SuppressLint("ApplySharedPref")
    static void end(Context ctx) { sp(ctx).edit().remove(K_ID).commit(); }

    /** Marks a version that crashed last time as failed. Returns true when it did something. */
    static boolean recover(Context ctx, LocalStore store) {
        String id = sp(ctx).getString(K_ID, null);
        if (id == null) return false;
        end(ctx);
        StoreDao dao = store.dao();
        ModelRow row = dao.model(id);
        if (row == null) return false;
        boolean wasActive = ModelRow.ACTIVE.equals(row.status);
        ModelRow previous = wasActive ? dao.modelWithStatus(row.packId, ModelRow.PREVIOUS) : null;
        ModelRuntime.switchSafely(row.packId, () -> {
            if (row.filePath != null && !new File(row.filePath).delete()) Log.w(Config.TAG, "model file not deleted");
            row.status = ModelRow.FAILED;
            row.reason = ModelChecks.LOAD_FAILED;
            row.filePath = null;
            dao.putModel(row);
            if (previous != null) {
                previous.status = ModelRow.ACTIVE;
                previous.switchedAtMs = System.currentTimeMillis();
                dao.putModel(previous);
            }
        });
        Log.w(Config.TAG, "model " + id + " crashed while loading: marked failed");
        ModelManager.queueReport(store, id, ModelBodies.FAILED, ModelChecks.LOAD_FAILED,
                previous == null ? null : previous.modelId);
        return true;
    }
}
