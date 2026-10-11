package com.careloop.patient.model;

import android.content.Context;
import android.util.Log;

import com.careloop.patient.Config;
import com.careloop.patient.data.ModelRow;

import java.io.File;
import java.util.HashMap;
import java.util.Map;

/**
 * The loaded active model for each pack. One lock covers every run and every switch, so a new version is
 * switched in between two runs, never during one.
 */
public final class ModelRuntime {
    private ModelRuntime() {}

    private static final Object LOCK = new Object();
    private static final Map<String, LiteRtRunner> LOADED = new HashMap<>();
    private static final Map<String, String> LOADED_ID = new HashMap<>();

    /** Runs the pack's active model. Returns null when it cannot be loaded. */
    static float[] run(Context ctx, ModelRow active, float[] inputs) {
        synchronized (LOCK) {
            LoadGuard.begin(ctx, active.modelId);
            try {
                LiteRtRunner r = LOADED.get(active.packId);
                if (r == null || !active.modelId.equals(LOADED_ID.get(active.packId))) {
                    if (r != null) r.close();
                    LOADED.remove(active.packId);
                    r = new LiteRtRunner(new File(active.filePath));
                    LOADED.put(active.packId, r);
                    LOADED_ID.put(active.packId, active.modelId);
                }
                return r.run(inputs);
            } catch (Exception e) {
                Log.w(Config.TAG, "model run failed: " + e.getClass().getSimpleName());
                return null;
            } finally {
                LoadGuard.end(ctx);
            }
        }
    }

    /** Runs {@code switcher} with no model run in progress, then drops the loaded model so the next run loads the new one. */
    static void switchSafely(String packId, Runnable switcher) {
        synchronized (LOCK) {
            switcher.run();
            LiteRtRunner r = LOADED.remove(packId);
            LOADED_ID.remove(packId);
            if (r != null) r.close();
        }
    }

    /** Before the model files are deleted. */
    public static void closeAll(Context ignored) {
        synchronized (LOCK) {
            for (LiteRtRunner r : LOADED.values()) r.close();
            LOADED.clear();
            LOADED_ID.clear();
        }
    }
}
