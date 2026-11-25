package com.careloop.patient.core.watch;

import java.util.ArrayDeque;

/**
 * What the sensor actually delivers: samples a second over the current stretch, and chunks made in the last hour (a
 * recording that is cut only at the 10-minute boundaries makes 6; many more means gaps are splitting it). Not
 * thread-safe: the sensor thread calls it.
 */
public final class RateMeter {
    /** Below this a 100 Hz recording is flagged. */
    public static final double LOW_HZ = 90;
    private static final long HOUR_MS = 3_600_000L;

    private long firstNanos, lastNanos;
    private int samples;
    private final ArrayDeque<Long> chunks = new ArrayDeque<>();

    public void sample(long eventNanos) {
        if (samples == 0) firstNanos = eventNanos;
        lastNanos = eventNanos;
        samples++;
    }

    /** Samples a second since the last {@link #restart}, or 0 with fewer than two samples. */
    public double achievedHz() {
        if (samples < 2 || lastNanos <= firstNanos) return 0;
        return (samples - 1) / ((lastNanos - firstNanos) / 1e9);
    }

    public int samples() { return samples; }

    /** Starts a new stretch (after a report). Chunk counts are kept. */
    public void restart() { samples = 0; }

    public static boolean isLow(double hz) { return hz < LOW_HZ; }

    public void chunk(long wallMs) { chunks.addLast(wallMs); }

    public int chunksInLastHour(long nowMs) {
        while (!chunks.isEmpty() && chunks.peekFirst() < nowMs - HOUR_MS) chunks.removeFirst();
        return chunks.size();
    }
}
