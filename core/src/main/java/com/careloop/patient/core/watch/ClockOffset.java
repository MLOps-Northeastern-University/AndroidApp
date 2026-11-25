package com.careloop.patient.core.watch;

/**
 * Turns SensorEvent.timestamp (nanoseconds since boot, on the elapsed-realtime clock) into epoch milliseconds. The
 * boot-to-wall-clock offset is measured again every second or so ({@link #measure}) and kept only when it moved by more
 * than {@link #MAX_SHIFT_MS}: small differences are the noise of reading two clocks, and keeping the old offset keeps
 * the timestamps of one chunk on one straight line. A bigger move (the clock was set, or the network time corrected it)
 * makes {@link #observe} return true, and the caller ends the chunk, so a chunk never holds a jump in time.
 */
public final class ClockOffset {
    public static final double MAX_SHIFT_MS = 20;

    private double offsetMs = Double.NaN;

    /** The offset now, from the wall clock and the elapsed-realtime clock read together. */
    public static double measure(long wallNowMs, long elapsedNowNanos) {
        return wallNowMs - elapsedNowNanos / 1e6;
    }

    /** True when a measured offset moved more than the limit from the kept one and is now the kept one. */
    public boolean observe(double measuredMs) {
        if (Double.isNaN(offsetMs)) {
            offsetMs = measuredMs;
            return false;
        }
        if (Math.abs(measuredMs - offsetMs) > MAX_SHIFT_MS) {
            offsetMs = measuredMs;
            return true;
        }
        return false;
    }

    public boolean hasOffset() { return !Double.isNaN(offsetMs); }

    /** Epoch milliseconds (with the fraction) of a sensor event's timestamp. */
    public double wallMs(long eventNanos) { return offsetMs + eventNanos / 1e6; }
}
