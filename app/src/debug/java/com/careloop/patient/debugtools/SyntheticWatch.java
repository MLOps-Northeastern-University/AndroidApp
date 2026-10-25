package com.careloop.patient.debugtools;

import android.content.Context;

import com.careloop.patient.Prefs;
import com.careloop.patient.core.plan.CarePlan;
import com.careloop.patient.core.plan.Medicine;
import com.careloop.patient.core.watch.AccelChunk;
import com.careloop.patient.core.watch.ChunkBuilder;
import com.careloop.patient.core.watch.WatchConfig;
import com.careloop.patient.core.watch.WearTime;
import com.careloop.patient.data.LocalStore;
import com.careloop.patient.watch.WatchChunks;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * Debug builds only. Makes the last two hours of wrist movement, as the watch would send it, and saves it through
 * WatchChunks like chunks from the watch. Minutes of sitting, light movement, and walking, one stretch off the wrist
 * that covers a whole chunk, a 5 Hz rest tremor that grows as the next levodopa dose gets close and fades after it,
 * and some dyskinesia about an hour after each dose. The samples come as sensor events (m/s², jittered times) through
 * ChunkBuilder, so the resampling and the chunk boundaries run too. The times ignore the recording hours, so the demo
 * works at any hour. Fixed seed. Blocking.
 */
public final class SyntheticWatch {
    public static final Duration SPAN = Duration.ofHours(2);
    private static final double G = ChunkBuilder.STANDARD_GRAVITY;
    private static final double TWO_PI = 2 * Math.PI;

    private SyntheticWatch() {}

    public static boolean isAvailable() { return true; }

    public static String run(Context ctx) {
        Context app = ctx.getApplicationContext();
        CarePlan plan = LocalStore.get(app).carePlan();
        if (!Prefs.get(app).isEnrolled() || plan == null || !plan.wantsWatch()) {
            return "Enroll with a plan that records the watch first (DEMO-PARK).";
        }
        WatchConfig cfg = plan.settings.watch;
        long end = System.currentTimeMillis();
        long start = end - SPAN.toMillis();
        List<AccelChunk> chunks = new ArrayList<>();
        ChunkBuilder b = new ChunkBuilder(cfg, chunks::add);
        Wrist w = new Wrist(start, doseTimes(plan), cfg.chunkMillis());
        Random jitter = new Random(7);
        double period = 1000.0 / cfg.rateHz;
        for (double t = start; t < end; t += period * (0.85 + 0.3 * jitter.nextDouble())) {
            double[] g = w.at(t);
            b.add(t, g[0] * G, g[1] * G, g[2] * G);
        }
        b.flush();
        int saved = 0, worn = 0;
        try {
            for (AccelChunk c : chunks) {
                WatchChunks.save(app, c.encode());
                saved++;
                worn += WearTime.wornMinutes(c);
            }
        } catch (IOException e) {
            return "Saved " + saved + " chunks, then: " + e.getMessage();
        }
        return String.format(Locale.US, "Saved %d watch chunks (%d min, %d min worn). Sync to send them.",
                saved, (end - start) / 60_000, worn);
    }

    /** Levodopa times, else every medicine's times, else four a day. */
    private static List<LocalTime> doseTimes(CarePlan plan) {
        List<LocalTime> levodopa = new ArrayList<>(), all = new ArrayList<>();
        for (Medicine m : plan.prescription.medicines) {
            all.addAll(m.times);
            if (m.name.toLowerCase(Locale.ROOT).contains("levodopa")) levodopa.addAll(m.times);
        }
        if (!levodopa.isEmpty()) return levodopa;
        if (!all.isEmpty()) return all;
        List<LocalTime> d = new ArrayList<>();
        for (int h = 8; h <= 20; h += 4) d.add(LocalTime.of(h, 0));
        return d;
    }

    /** One wrist's acceleration in g at any time in the span, from a schedule fixed by the seed. */
    private static final class Wrist {
        private static final int SIT = 0, LIGHT = 1, WALK = 2, OFF = 3;
        private final long start;
        private final List<LocalTime> doses;
        private final long offFrom, offTo;   // the stretch off the wrist, covering one whole chunk
        private final int[] activity;        // per minute
        private final double[][] tilt;       // per minute: the forearm's two angles, in radians
        private final double[] phase = new double[8];

        Wrist(long start, List<LocalTime> doses, long chunkMs) {
            this.start = start;
            this.doses = doses;
            Random r = new Random(42);
            int minutes = (int) (SPAN.toMinutes() + 2);
            activity = new int[minutes];
            tilt = new double[minutes][2];
            for (int m = 0; m < minutes; m++) {
                double p = r.nextDouble();
                activity[m] = p < 0.55 ? SIT : p < 0.85 ? LIGHT : WALK;
                tilt[m][0] = -0.6 + 1.2 * r.nextDouble();
                tilt[m][1] = -0.4 + 0.8 * r.nextDouble();
            }
            for (int k = 0; k < phase.length; k++) phase[k] = TWO_PI * r.nextDouble();
            long firstBoundary = ((start + 30 * 60_000L) / chunkMs + 1) * chunkMs;
            offFrom = firstBoundary - 60_000L;
            offTo = firstBoundary + chunkMs + 60_000L;
        }

        double[] at(double t) {
            if (t >= offFrom && t < offTo) {
                // On a table, face up: gravity and sensor noise only.
                return new double[]{noise(t, 1), noise(t, 2), 1.0 + noise(t, 3)};
            }
            double s = (t - start) / 1000.0;
            int m = Math.min(activity.length - 2, (int) (s / 60));
            double f = (s - m * 60) / 60, ease = (1 - Math.cos(Math.PI * f)) / 2;
            double a = tilt[m][0] + (tilt[m + 1][0] - tilt[m][0]) * ease;
            double c = tilt[m][1] + (tilt[m + 1][1] - tilt[m][1]) * ease;
            double gx = Math.sin(a) * Math.cos(c), gy = Math.sin(c), gz = Math.cos(a) * Math.cos(c);
            double x = 0, y = 0, z = 0;
            switch (activity[m]) {
                case WALK:
                    x += 0.30 * Math.sin(TWO_PI * 0.9 * s + phase[0]);
                    z += 0.25 * Math.sin(TWO_PI * 1.8 * s + phase[1]) + 0.08 * Math.sin(TWO_PI * 3.6 * s);
                    break;
                case LIGHT:
                    x += 0.10 * Math.sin(TWO_PI * 0.6 * s + phase[2]);
                    y += 0.08 * Math.sin(TWO_PI * 1.3 * s + phase[3]);
                    break;
                default:
                    x += 0.05 * Math.sin(TWO_PI * 0.7 * s + phase[4]);
                    z += 0.04 * Math.sin(TWO_PI * 1.6 * s + phase[5]);
            }
            double[] state = medicine(t);
            double tremor = state[0] * (activity[m] == WALK ? 0.3 : 1.0) * (0.8 + 0.2 * Math.sin(TWO_PI * 0.05 * s));
            x += tremor * Math.sin(TWO_PI * 5.2 * s);
            y += 0.6 * tremor * Math.sin(TWO_PI * 5.2 * s + 1.1);
            double dysk = state[1];
            x += dysk * (Math.sin(TWO_PI * 1.3 * s + phase[6]) + 0.6 * Math.sin(TWO_PI * 2.9 * s));
            y += dysk * Math.sin(TWO_PI * 2.1 * s + phase[7]);
            return new double[]{gx + x + noise(t, 1), gy + y + noise(t, 2), gz + z + noise(t, 3)};
        }

        /** {tremor, dyskinesia} amplitudes in g from the hours since the last dose and until the next. */
        private double[] medicine(double t) {
            ZonedDateTime now = Instant.ofEpochMilli((long) t).atZone(ZoneId.systemDefault());
            double since = 24, until = 24;
            for (LocalTime d : doses) {
                for (int day = -1; day <= 1; day++) {
                    ZonedDateTime at = now.toLocalDate().plusDays(day).atTime(d).atZone(now.getZone());
                    double h = Duration.between(at, now).toMillis() / 3_600_000.0;
                    if (h >= 0) since = Math.min(since, h);
                    else until = Math.min(until, -h);
                }
            }
            double tremor;
            if (since < 0.5) tremor = 0.02 + 0.10 * (1 - since / 0.5);            // the dose is taking effect
            else if (until < 1.5) tremor = 0.02 + 0.10 * (1 - until / 1.5);       // wearing off before the next
            else tremor = 0.02;
            double dysk = since > 0.8 && since < 1.4 ? 0.06 : 0.0;
            return new double[]{tremor, dysk};
        }

        /** Small fixed noise, about 0.002 g, the same for the same time and axis. */
        private static double noise(double t, int axis) {
            long h = Double.doubleToLongBits(t) * 0x9E3779B97F4A7C15L + axis * 0xBF58476D1CE4E5B9L;
            h ^= h >>> 31;
            h *= 0x94D049BB133111EBL;
            h ^= h >>> 29;
            return ((h >>> 11) / (double) (1L << 53) - 0.5) * 0.007;
        }
    }
}
