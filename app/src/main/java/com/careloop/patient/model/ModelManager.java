package com.careloop.patient.model;

import android.content.Context;
import android.util.Log;

import com.careloop.patient.Config;
import com.careloop.patient.core.model.Features;
import com.careloop.patient.core.model.ModelAssignment;
import com.careloop.patient.core.model.ModelBodies;
import com.careloop.patient.core.model.ModelChecks;
import com.careloop.patient.core.model.ModelDecision;
import com.careloop.patient.core.sync.CallOutcome;
import com.careloop.patient.data.LocalStore;
import com.careloop.patient.data.ModelRow;
import com.careloop.patient.data.StoreDao;
import com.careloop.patient.net.ApiException;
import com.careloop.patient.net.CareLoopApi;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * Endpoints 14 to 16. The API decides which version runs; the phone downloads it, checks its size and
 * sha256, loads it with LiteRT, runs every test case, switches between two runs, keeps the previous file for
 * rollback, and reports what really runs. A file that fails its checks is never used and never tried again.
 */
public final class ModelManager {
    private ModelManager() {}

    public static final Duration CHECK_EVERY = Duration.ofHours(24);
    private static final String STATE_PENDING_STATUS = "model_status_pending";

    /** True when the daily check is due (the last successful check is more than 24 hours old). */
    public static boolean due(LocalStore store, Instant now) {
        return now.toEpochMilli() - store.stateLong(LocalStore.STATE_MODELS_CHECKED_MS) > CHECK_EVERY.toMillis();
    }

    /** Throws ApiException when a call failed; the caller applies the contract's retry rules. */
    public static void check(Context ctx, CareLoopApi api, String token, LocalStore store) throws ApiException {
        Context app = ctx.getApplicationContext();
        LoadGuard.recover(app, store);
        flushReports(api, token, store);
        CareLoopApi.Fetched f = api.getModels(token, store.state(LocalStore.STATE_MODELS_ETAG));
        if (!f.unchanged()) {
            for (ModelAssignment a : ModelAssignment.parseList(f.body)) handle(app, api, token, store, a);
            store.setState(LocalStore.STATE_MODELS_ETAG, f.etag);
        }
        store.setState(LocalStore.STATE_MODELS_CHECKED_MS, Long.toString(System.currentTimeMillis()));
    }

    private static void handle(Context app, CareLoopApi api, String token, LocalStore store, ModelAssignment a)
            throws ApiException {
        StoreDao dao = store.dao();
        ModelRow active = dao.modelWithStatus(a.packId, ModelRow.ACTIVE);
        ModelRow previous = dao.modelWithStatus(a.packId, ModelRow.PREVIOUS);
        int d = ModelDecision.decide(a, active == null ? null : active.modelId, previous == null ? null : previous.modelId,
                dao.failedModelIds(), Features.SUPPORTED_SPECS, api.appVersion());
        String activeId = active == null ? null : active.modelId;
        switch (d) {
            case ModelDecision.UNSUPPORTED:
                if (dao.model(a.modelId) == null) {
                    dao.putModel(row(a, ModelRow.FAILED, null, ModelChecks.UNSUPPORTED_FEATURE_SPEC));
                    report(api, token, store, a.modelId, ModelBodies.UNSUPPORTED, ModelChecks.UNSUPPORTED_FEATURE_SPEC, activeId);
                }
                break;
            case ModelDecision.SWITCH_BACK:
                ModelRuntime.switchSafely(a.packId, () -> {
                    previous.status = ModelRow.ACTIVE;
                    previous.switchedAtMs = System.currentTimeMillis();
                    dao.putModel(previous);
                    if (active != null) {
                        active.status = ModelRow.PREVIOUS;
                        dao.putModel(active);
                    }
                });
                Log.i(Config.TAG, "model rolled back to " + a.modelId);
                report(api, token, store, a.modelId, ModelBodies.ROLLED_BACK, null, activeId);
                break;
            case ModelDecision.DOWNLOAD:
                download(app, api, token, store, a, active, previous);
                break;
            default:
                break;   // KEEP or SKIP
        }
    }

    private static void download(Context app, CareLoopApi api, String token, LocalStore store, ModelAssignment a,
                                 ModelRow active, ModelRow previous) throws ApiException {
        StoreDao dao = store.dao();
        File dir = new File(app.getFilesDir(), "models");
        if (!dir.exists() && !dir.mkdirs()) Log.w(Config.TAG, "model folder not created");
        File tmp = new File(dir, a.modelId + ".download");
        dao.putModel(row(a, ModelRow.DOWNLOADING, null, null));
        String headerSha;
        try {
            headerSha = api.downloadModelFile(token, a.file, tmp);
        } catch (ApiException e) {
            delete(tmp);
            dao.deleteModel(a.modelId);   // not a bad file: try again with backoff
            throw e;
        }
        String reason = verify(app, tmp, a, headerSha);
        String activeId = active == null ? null : active.modelId;
        if (reason != null) {
            delete(tmp);
            dao.putModel(row(a, ModelRow.FAILED, null, reason));
            Log.w(Config.TAG, "model " + a.modelId + " failed: " + reason);   // log-ok: a ModelChecks code
            report(api, token, store, a.modelId, ModelBodies.FAILED, reason, activeId);
            return;
        }
        File file = new File(dir, a.modelId + ".tflite");
        if (!tmp.renameTo(file)) {
            delete(tmp);
            dao.deleteModel(a.modelId);
            return;
        }
        report(api, token, store, a.modelId, ModelBodies.DOWNLOADED, null, activeId);
        ModelRuntime.switchSafely(a.packId, () -> {
            if (previous != null) {   // keep one previous version for rollback; older files go
                delete(new File(previous.filePath == null ? "" : previous.filePath));
                dao.deleteModel(previous.modelId);
            }
            if (active != null) {
                active.status = ModelRow.PREVIOUS;
                dao.putModel(active);
            }
            ModelRow now = row(a, ModelRow.ACTIVE, file.getAbsolutePath(), null);
            now.sha256 = a.sha256;
            now.switchedAtMs = System.currentTimeMillis();
            dao.putModel(now);
        });
        Log.i(Config.TAG, "model switched to " + a.modelId);
        report(api, token, store, a.modelId, ModelBodies.ACTIVE, null, activeId);
    }

    /** Null when the file passes, else the contract reason. A wrong size counts as SHA_MISMATCH. */
    static String verify(Context app, File f, ModelAssignment a, String headerSha) {
        if (a.sizeBytes > 0 && f.length() != a.sizeBytes) return ModelChecks.SHA_MISMATCH;
        try (InputStream in = new FileInputStream(f)) {
            String sha = ModelChecks.sha256Hex(in);
            if (a.sha256 == null || !sha.equalsIgnoreCase(a.sha256)) return ModelChecks.SHA_MISMATCH;
            if (headerSha != null && !sha.equalsIgnoreCase(headerSha.trim())) return ModelChecks.SHA_MISMATCH;
        } catch (IOException e) {
            return ModelChecks.SHA_MISMATCH;
        }
        LoadGuard.begin(app, a.modelId);
        try (LiteRtRunner r = new LiteRtRunner(f)) {
            return ModelChecks.firstFailingTestCase(r, a.testCases) >= 0 ? ModelChecks.TEST_CASE_FAILED : null;
        } catch (Exception | UnsatisfiedLinkError e) {
            return ModelChecks.LOAD_FAILED;
        } finally {
            LoadGuard.end(app);
        }
    }

    private static ModelRow row(ModelAssignment a, String status, String path, String reason) {
        ModelRow r = new ModelRow();
        r.modelId = a.modelId;
        r.packId = a.packId == null ? "" : a.packId;
        r.version = a.version;
        r.status = status;
        r.filePath = path;
        r.reason = reason;
        r.assignment = a.json == null ? "{}" : a.json;
        return r;
    }

    // ---- endpoint 16, with a small queue so a report is not lost offline

    private static void report(CareLoopApi api, String token, LocalStore store, String modelId, String status,
                               String reason, String previousModelId) {
        try {
            JSONObject body = ModelBodies.status(modelId, status, reason, previousModelId, api.appVersion(), Instant.now());
            try {
                api.postModelStatus(token, body);
            } catch (ApiException e) {
                int o = e.outcome();
                if (o == CallOutcome.RETRY || o == CallOutcome.WAIT) queue(store, body);
                Log.w(Config.TAG, "model status not sent: " + e.brief());
            }
        } catch (JSONException e) {
            Log.w(Config.TAG, "model status not built");
        }
    }

    /** A report to send at the next check (used after a crash, when there is no call in progress). */
    static void queueReport(LocalStore store, String modelId, String status, String reason, String previousModelId) {
        try {
            queue(store, ModelBodies.status(modelId, status, reason, previousModelId, com.careloop.patient.BuildConfig.VERSION_NAME,
                    Instant.now()));
        } catch (JSONException ignored) {
            // Best effort.
        }
    }

    private static void queue(LocalStore store, JSONObject body) {
        try {
            String s = store.state(STATE_PENDING_STATUS);
            JSONArray a = s == null ? new JSONArray() : new JSONArray(s);
            a.put(body);
            store.setState(STATE_PENDING_STATUS, a.toString());
        } catch (JSONException ignored) {
            // A report is best effort; the next one says the same thing.
        }
    }

    private static void flushReports(CareLoopApi api, String token, LocalStore store) throws ApiException {
        String s = store.state(STATE_PENDING_STATUS);
        if (s == null) return;
        try {
            JSONArray a = new JSONArray(s);
            for (int i = 0; i < a.length(); i++) {
                try {
                    api.postModelStatus(token, a.getJSONObject(i));
                } catch (ApiException e) {
                    int o = e.outcome();
                    if (o == CallOutcome.RETRY || o == CallOutcome.WAIT) {
                        JSONArray rest = new JSONArray();
                        for (int j = i; j < a.length(); j++) rest.put(a.get(j));
                        store.setState(STATE_PENDING_STATUS, rest.toString());
                        throw e;
                    }
                }
            }
        } catch (JSONException ignored) {
            // Unreadable queue: drop it.
        }
        store.setState(STATE_PENDING_STATUS, null);
    }

    /** The active model row for each pack, for the debug screen. */
    public static List<ModelRow> rows(LocalStore store) { return store.dao().models(); }

    private static void delete(File f) {
        if (f.exists() && !f.delete()) Log.w(Config.TAG, "model file not deleted");
    }
}
