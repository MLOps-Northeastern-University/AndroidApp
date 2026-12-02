package com.careloop.patient.debugtools;

import android.content.Context;

import com.careloop.patient.Prefs;
import com.careloop.patient.core.plan.CarePlan;
import com.careloop.patient.core.watch.AccelChunk;
import com.careloop.patient.core.watch.ChunkBuilder;
import com.careloop.patient.core.watch.WatchConfig;
import com.careloop.patient.core.watch.WearTime;
import com.careloop.patient.data.LocalStore;
import com.careloop.patient.sync.WorkScheduler;
import com.careloop.patient.watch.WatchChunks;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.zip.GZIPInputStream;

/**
 * Debug and staging builds only. Replays two real hours of the COPS dataset (COPS-11, Day 1 13:00 to 15:00, the right
 * wrist, which is that participant's dominant side; assets/cops_2h.bin, made by tools/make_cops_stream.py) as if the
 * watch had just recorded them: the times are shifted so the last sample is now. The samples go through ChunkBuilder
 * like sensor events, so the chunks are the watch's (10 minutes, wall-clock boundaries, CLA1). Each finished chunk is
 * saved through WatchChunks and sent at once by a sync that only has the outbox to send, a short pause apart, so the
 * server sees them arrive one after another. Works for any enrolled patient, whatever the plan. Test patient only: the server scores this as the patient's wrist.
 */
public final class CopsStream {
    private static final String ASSET = "cops_2h.bin";
    private static final int RATE_HZ = 100;
    private static final double COUNTS_PER_G = 4096.0;
    private static final long PAUSE_MS = 1500;

    private CopsStream() {}

    /** Blocking. Reports progress lines as it goes and returns the last one. */
    public static String run(Context ctx, Consumer<String> progress) {
        Context app = ctx.getApplicationContext();
        CarePlan plan = LocalStore.get(app).carePlan();
        Prefs prefs = Prefs.get(app);
        if (!prefs.isEnrolled() || prefs.isEnded() || plan == null) {
            return "Enroll with a clinic code first.";
        }
        short[] counts;
        try {
            counts = load(app);
        } catch (IOException e) {
            return "Could not read the COPS data: " + e.getMessage();
        }
        int n = counts.length / 3;
        WatchConfig cfg = plan.wantsWatch() ? plan.settings.watch : WatchConfig.DEFAULT;
        long period = 1000L / RATE_HZ;
        long start = System.currentTimeMillis() - (long) n * period;
        int[] sent = {0, 0};   // chunks, worn minutes
        String[] problem = {null};
        ChunkBuilder b = new ChunkBuilder(cfg, c -> {
            if (problem[0] != null) return;
            try {
                WatchChunks.save(app, c.encode(), true);
                WorkScheduler.syncNow(app, WorkScheduler.REASON_ACTION, false, false);
                sent[0]++;
                sent[1] += WearTime.wornMinutes(c);
                progress.accept(String.format(Locale.US, "Streamed chunk %d: %d samples", sent[0], c.samples()));
                Thread.sleep(PAUSE_MS);
            } catch (IOException e) {
                problem[0] = "Stopped after " + sent[0] + " chunks: " + e.getMessage();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                problem[0] = "Interrupted after " + sent[0] + " chunks.";
            }
        });
        double g = ChunkBuilder.STANDARD_GRAVITY;
        for (int i = 0; i < n && problem[0] == null; i++) {
            b.add(start + (long) i * period, counts[3 * i] / COUNTS_PER_G * g, counts[3 * i + 1] / COUNTS_PER_G * g,
                    counts[3 * i + 2] / COUNTS_PER_G * g);
        }
        if (problem[0] == null) b.flush();
        if (problem[0] != null) return problem[0];
        return String.format(Locale.US, "Streamed %d COPS chunks (%d min of wrist movement, %d min worn). The server gets them as the syncs run.",
                sent[0], n / RATE_HZ / 60, sent[1]);
    }

    /** x, y, z per sample as int16 counts at 4096 a g, 100 Hz. */
    private static short[] load(Context app) throws IOException {
        ByteArrayOutputStream raw = new ByteArrayOutputStream(1 << 22);
        try (InputStream in = new GZIPInputStream(app.getAssets().open(ASSET))) {
            byte[] buf = new byte[1 << 16];
            int k;
            while ((k = in.read(buf)) > 0) raw.write(buf, 0, k);
        }
        ByteBuffer bb = ByteBuffer.wrap(raw.toByteArray()).order(ByteOrder.LITTLE_ENDIAN);
        short[] out = new short[bb.remaining() / 6 * 3];
        for (int i = 0; i < out.length; i++) out[i] = bb.getShort();
        return out;
    }
}
