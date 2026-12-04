package com.careloop.patient.debugtools;

import android.content.Context;
import android.util.AtomicFile;
import android.util.Log;

import com.careloop.patient.sync.SyncEngine;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

/**
 * Debug and staging builds only: the one copy of the live feed (FeedLog), kept in the replay folder so it outlives the
 * process. The service adds events; the sync's item listener (registered at the app's start) reports what became of
 * each outbox item; the live feed screen reads it.
 */
final class Feed {
    private static final String TAG = "CareLoopReplay";
    private static final String FILE = "feed.json";
    private static FeedLog log;

    private Feed() {}

    /** Hears every outbox item the sync sends, so the feed shows the server's real answer. */
    static void listen(Context ctx) {
        Context app = ctx.getApplicationContext();
        SyncEngine.itemListener = (type, clientId, outcome, code) -> outcome(app, clientId, outcome, code);
    }

    static synchronized void add(Context ctx, FeedLog.Event e) {
        load(ctx).add(e, LocalDate.now());
        save(ctx);
        com.careloop.patient.CareLoopApp.notifyChanged();
    }

    static synchronized void outcome(Context ctx, String clientId, String outcome, String code) {
        FeedLog f = load(ctx);
        long before = f.counters(LocalDate.now()).lastSentMs;
        boolean ours = f.outcome(clientId, outcome, code, System.currentTimeMillis(), LocalDate.now());
        // Saved when it touched the feed; with no feed yet (no replay), "last sent" is only kept in memory.
        if (ours || (f.size() > 0 && f.counters(LocalDate.now()).lastSentMs != before)) save(ctx);
    }

    static synchronized List<FeedLog.Event> events(Context ctx) { return load(ctx).newestFirst(); }

    static synchronized FeedLog.Counters counters(Context ctx) { return load(ctx).counters(LocalDate.now()); }

    static synchronized void clear(Context ctx) {
        log = new FeedLog();
        new AtomicFile(file(ctx)).delete();
    }

    private static FeedLog load(Context ctx) {
        if (log != null) return log;
        File f = file(ctx);
        log = new FeedLog();
        if (!f.exists()) return log;
        try (FileInputStream in = new AtomicFile(f).openRead()) {
            byte[] b = new byte[(int) f.length()];
            int off = 0, n;
            while (off < b.length && (n = in.read(b, off, b.length - off)) > 0) off += n;
            log = FeedLog.fromJson(new JSONObject(new String(b, 0, off, StandardCharsets.UTF_8)));
        } catch (IOException | JSONException e) {
            Log.w(TAG, "feed not read: " + e.getClass().getSimpleName());
        }
        return log;
    }

    private static void save(Context ctx) {
        File f = file(ctx);
        File dir = f.getParentFile();
        if (dir != null && !dir.exists() && !dir.mkdirs()) return;
        AtomicFile af = new AtomicFile(f);
        FileOutputStream os = null;
        try {
            byte[] b = log.toJson().toString().getBytes(StandardCharsets.UTF_8);
            os = af.startWrite();
            os.write(b);
            af.finishWrite(os);
        } catch (IOException | JSONException e) {
            if (os != null) af.failWrite(os);
            Log.w(TAG, "feed not saved: " + e.getClass().getSimpleName());
        }
    }

    private static File file(Context ctx) { return new File(DemoReplay.dir(ctx), FILE); }
}
