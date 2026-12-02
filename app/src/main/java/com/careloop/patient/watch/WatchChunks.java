package com.careloop.patient.watch;

import android.content.Context;
import android.util.AtomicFile;
import android.util.Log;

import com.careloop.patient.Config;
import com.careloop.patient.Prefs;
import com.careloop.patient.core.json.Js;
import com.careloop.patient.core.plan.CarePlan;
import com.careloop.patient.core.sync.Outbox;
import com.careloop.patient.core.watch.AccelChunk;
import com.careloop.patient.core.watch.DataLayer;
import com.careloop.patient.core.watch.HourFeatures;
import com.careloop.patient.core.watch.WatchUpload;
import com.careloop.patient.core.watch.WearTime;
import com.careloop.patient.crypto.VaultCipher;
import com.careloop.patient.crypto.VaultException;
import com.careloop.patient.data.LocalStore;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Wrist movement chunks on the phone, from the watch (WatchListenerService), the demo tools, or the phone-only test
 * path. Each chunk is checked, sealed with the vault key into a file of its own, and queued (outbox type
 * watch_chunk) with a small description; the sync sends it and deletes the file. Destroying the vault key at the
 * end makes every file unreadable, and clean-up deletes the folder. Today's wear time and the newest chunk's end
 * are kept for Today and the data check.
 */
public final class WatchChunks {
    static final String DIR = "watch";
    public static final String STATE_LAST_END_MS = "watch_last_end_ms";
    /** The newest chunk end the models have run on, so new movement runs them again. */
    public static final String STATE_SCORED_END_MS = "watch_scored_end_ms";
    private static final String STATE_WORN = "watch_worn_";   // + the date: sealed {"chunks": {client_id: minutes}}
    /** Sealed {"chunks": {client_id: {"start_ms", "move": [...], "tremor": [...]}}}: 1-second epochs for spec 3. */
    private static final String STATE_EPOCHS = "watch_epochs";
    private static final Duration EPOCHS_KEPT = Duration.ofMinutes(90);
    /** Chunks the API does not take yet (the Backend has no watch call) wait this long, then go. */
    public static final Duration KEEP_UNSENT = Duration.ofDays(7);

    private WatchChunks() {}

    /** Blocking. Saves and queues one encoded chunk; returns its client id. */
    public static String save(Context ctx, byte[] encoded) throws IOException {
        return save(ctx, encoded, false);
    }

    /**
     * As {@link #save(Context, byte[])}; with {@code anyPlan} the plan need not record the watch (the COPS replay in
     * the test tools works for any enrolled patient, whatever the plan).
     */
    public static synchronized String save(Context ctx, byte[] encoded, boolean anyPlan) throws IOException {
        Context app = ctx.getApplicationContext();
        Prefs prefs = Prefs.get(app);
        LocalStore store = LocalStore.get(app);
        CarePlan plan = store.carePlan();
        if (!prefs.isEnrolled() || prefs.isEnded() || plan == null || (!anyPlan && !plan.wantsWatch())) {
            throw new IOException("this enrollment does not record the watch");
        }
        AccelChunk c = AccelChunk.decode(encoded);
        int worn = WearTime.wornMinutes(c);
        String name = DataLayer.chunkName(c.clientId()) + ".bin";
        write(new File(dir(app), name), encoded);
        try {
            store.enqueue(Outbox.WATCH, c.clientId(), WatchUpload.describe(c, encoded, name, plan.settings.watch.wrist, worn));
            recordWorn(store, c, worn);
            recordEpochs(store, c);
        } catch (JSONException e) {
            throw new IOException("chunk description", e);
        }
        if (c.endMs() > store.stateLong(STATE_LAST_END_MS)) store.setState(STATE_LAST_END_MS, Long.toString(c.endMs()));
        Log.i(Config.TAG, "watch chunk saved: " + c.samples() + " samples, " + worn + " worn minutes");
        return c.clientId();
    }

    /** The chunk for an outbox item, or null when its file is gone or cannot be opened (the key is gone). */
    public static byte[] read(Context ctx, JSONObject description) {
        String name = Js.str(description, "file");
        if (name == null) return null;
        File f = new File(dir(ctx.getApplicationContext()), name);
        if (!f.exists()) return null;
        try (FileInputStream in = new AtomicFile(f).openRead()) {
            byte[] sealed = new byte[(int) f.length()];
            int off = 0, n;
            while (off < sealed.length && (n = in.read(sealed, off, sealed.length - off)) > 0) off += n;
            return VaultCipher.decrypt(sealed);
        } catch (IOException | VaultException e) {
            return null;
        }
    }

    public static void delete(Context ctx, JSONObject description) {
        String name = Js.str(description, "file");
        if (name != null) new AtomicFile(new File(dir(ctx.getApplicationContext()), name)).delete();
    }

    /**
     * Drops queued chunks older than {@link #KEEP_UNSENT}, with their files. They wait when the API has no watch call
     * yet (a 404); the phone does not keep days of raw movement it cannot send.
     */
    public static void prune(Context ctx, Instant now) {
        Context app = ctx.getApplicationContext();
        LocalStore store = LocalStore.get(app);
        List<LocalStore.Item> old = new ArrayList<>();
        for (LocalStore.Item it : store.pending(Outbox.WATCH, 10_000)) {
            Instant start = Js.instant(it.body, "start");
            if (start == null || start.isBefore(now.minus(KEEP_UNSENT))) old.add(it);
        }
        if (old.isEmpty()) return;
        for (LocalStore.Item it : old) delete(app, it.body);
        store.removeFromOutbox(old);
        Log.w(Config.TAG, "watch chunks dropped after " + KEEP_UNSENT.toDays() + " days unsent: " + old.size());
    }

    /** Minutes the watch was worn on a day in the phone's zone, from the chunks saved that day. */
    public static int wornMinutesOn(Context ctx, LocalDate day) {
        JSONObject chunks = Js.obj(LocalStore.get(ctx.getApplicationContext()).sealedState(STATE_WORN + day), "chunks");
        if (chunks == null) return 0;
        int sum = 0;
        for (Iterator<String> it = chunks.keys(); it.hasNext(); ) sum += chunks.optInt(it.next());
        return sum;
    }

    /** The end of the newest chunk, or null before the first. */
    public static Instant lastChunkEnd(Context ctx) {
        long ms = LocalStore.get(ctx.getApplicationContext()).stateLong(STATE_LAST_END_MS);
        return ms <= 0 ? null : Instant.ofEpochMilli(ms);
    }

    /**
     * The spec 3 wrist features of the hour up to {@code now} ({@link HourFeatures#NAMES} order), from the epochs of
     * the chunks saved in it, or null with under a minute of them. Only the summary leaves this method.
     */
    public static double[] lastHourFeatures(Context ctx, Instant now) {
        JSONObject chunks = Js.obj(LocalStore.get(ctx.getApplicationContext()).sealedState(STATE_EPOCHS), "chunks");
        if (chunks == null) return null;
        long from = now.minus(Duration.ofHours(1)).toEpochMilli(), to = now.toEpochMilli();
        java.util.TreeMap<Long, double[]> bySecond = new java.util.TreeMap<>();
        for (Iterator<String> it = chunks.keys(); it.hasNext(); ) {
            JSONObject c = chunks.optJSONObject(it.next());
            if (c == null) continue;
            long start = c.optLong("start_ms");
            JSONArray move = c.optJSONArray("move"), tremor = c.optJSONArray("tremor");
            if (move == null || tremor == null || move.length() != tremor.length()) continue;
            for (int i = 0; i < move.length(); i++) {
                long end = start + (i + 1) * 1000L;
                if (end > from && end <= to) bySecond.put(end, new double[]{move.optDouble(i), tremor.optDouble(i)});
            }
        }
        double[] move = new double[bySecond.size()], tremor = new double[bySecond.size()];
        int i = 0;
        for (double[] e : bySecond.values()) {
            move[i] = e[0];
            tremor[i++] = e[1];
        }
        return HourFeatures.summarise(move, tremor);
    }

    /** Keeps the chunk's 1-second epochs (at 100 Hz only) for the last {@link #EPOCHS_KEPT}. */
    private static void recordEpochs(LocalStore store, AccelChunk c) throws JSONException {
        HourFeatures.Epochs e = HourFeatures.epochs(c);
        if (e == null) return;
        JSONObject state = store.sealedState(STATE_EPOCHS);
        JSONObject chunks = state == null ? null : state.optJSONObject("chunks");
        if (chunks == null) chunks = new JSONObject();
        JSONArray move = new JSONArray(), tremor = new JSONArray();
        for (int i = 0; i < e.move.length; i++) {
            move.put((double) (float) e.move[i]);
            tremor.put((double) (float) e.tremor[i]);
        }
        chunks.put(c.clientId(), new JSONObject().put("start_ms", c.startMs).put("move", move).put("tremor", tremor));
        long newest = 0;
        for (Iterator<String> it = chunks.keys(); it.hasNext(); ) newest = Math.max(newest, chunks.getJSONObject(it.next()).optLong("start_ms"));
        List<String> old = new ArrayList<>();
        for (Iterator<String> it = chunks.keys(); it.hasNext(); ) {
            String k = it.next();
            if (chunks.getJSONObject(k).optLong("start_ms") < newest - EPOCHS_KEPT.toMillis()) old.add(k);
        }
        for (String k : old) chunks.remove(k);
        store.setSealedState(STATE_EPOCHS, new JSONObject().put("chunks", chunks));
    }

    /** Counted once per chunk, so a chunk the watch sends again is not counted twice. */
    private static void recordWorn(LocalStore store, AccelChunk c, int worn) throws JSONException {
        String key = STATE_WORN + Instant.ofEpochMilli(c.startMs).atZone(ZoneId.systemDefault()).toLocalDate();
        JSONObject day = store.sealedState(key);
        if (day == null) day = new JSONObject().put("chunks", new JSONObject());
        day.getJSONObject("chunks").put(c.clientId(), worn);
        store.setSealedState(key, day);
    }

    private static void write(File f, byte[] encoded) throws IOException {
        VaultCipher.createKeyIfMissing();
        byte[] sealed;
        try {
            sealed = VaultCipher.encrypt(encoded);
        } catch (VaultException e) {
            throw new IOException("vault", e);
        }
        AtomicFile af = new AtomicFile(f);
        FileOutputStream os = af.startWrite();
        try {
            os.write(sealed);
            af.finishWrite(os);
        } catch (IOException e) {
            af.failWrite(os);
            throw e;
        }
    }

    static File dir(Context app) {
        File d = new File(app.getFilesDir(), DIR);
        if (!d.exists() && !d.mkdirs()) Log.w(Config.TAG, "watch folder not created");
        return d;
    }
}
