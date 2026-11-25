package com.careloop.patient.core.watch;

/**
 * Turns accelerometer events, at whatever times the sensor delivers them and in m/s², into chunks at the configured
 * rate in g. Each sample time on the fixed grid takes the value on the straight line between the two events around
 * it. Chunks end on the wall clock's chunk boundaries (10:00, 10:10, ...), so the phone, the server, and the portal
 * cut the day the same way; the first and last chunk of a recording may be shorter. A gap of more than
 * the gap limit ({@link #MAX_GAP_MS} for the watch, {@link #PHONE_MAX_GAP_MS} for the phone's own sensor) between events ends the chunk; the next one starts after the gap, so a gap never becomes
 * made-up samples. Not thread-safe: one sensor thread calls it.
 */
public final class ChunkBuilder {
    public static final double STANDARD_GRAVITY = 9.80665;   // m/s² in one g
    public static final long MAX_GAP_MS = 1000;
    /** The phone's own sensor: the model's pipeline splits its signal at gaps over 50 ms, so a gap is never bridged. */
    public static final long PHONE_MAX_GAP_MS = 50;

    public interface Sink { void chunk(AccelChunk c); }

    private final WatchConfig cfg;
    private final Sink sink;
    private final long maxGapMs;
    private final double period;   // ms between samples
    private short[] buf;
    private int count;             // samples in buf
    private double firstT;         // time of the first sample in buf
    private double boundary;       // the chunk ends at this time
    private double nextT;          // the next grid time
    private double lastT = Double.NaN;
    private double lastX, lastY, lastZ;   // in g

    public ChunkBuilder(WatchConfig cfg, Sink sink) {
        this(cfg, sink, MAX_GAP_MS);
    }

    public ChunkBuilder(WatchConfig cfg, Sink sink, long maxGapMs) {
        this.cfg = cfg;
        this.sink = sink;
        this.maxGapMs = maxGapMs;
        this.period = 1000.0 / cfg.rateHz;
        this.buf = new short[cfg.samplesPerChunk() * 3];
    }

    /** One sensor event: epoch milliseconds (fractions allowed) and m/s² on each axis. */
    public void add(double tMs, double x, double y, double z) {
        double gx = x / STANDARD_GRAVITY, gy = y / STANDARD_GRAVITY, gz = z / STANDARD_GRAVITY;
        if (Double.isNaN(lastT) || tMs - lastT > maxGapMs) {
            flush();
            startAt(tMs);
            set(tMs, gx, gy, gz);
            return;
        }
        if (tMs <= lastT) return;   // a repeated or out-of-order event
        while (nextT <= tMs) {
            double f = (nextT - lastT) / (tMs - lastT);
            append(lastX + f * (gx - lastX), lastY + f * (gy - lastY), lastZ + f * (gz - lastZ));
            nextT += period;
            if (nextT >= boundary) {
                emit();
                firstT = nextT;
                boundary = nextBoundary(nextT);
            }
        }
        set(tMs, gx, gy, gz);
    }

    /** Sends the chunk so far (at a stop, or before a gap). Nothing happens when it is empty. */
    public void flush() {
        emit();
        lastT = Double.NaN;
    }

    private void startAt(double t) {
        // The first grid time at or after t, counted from the chunk boundary before it.
        double start = Math.floor(t / cfg.chunkMillis()) * cfg.chunkMillis();
        nextT = start + Math.ceil((t - start) / period) * period;
        firstT = nextT;
        boundary = nextBoundary(nextT);
    }

    private double nextBoundary(double t) {
        return (Math.floor(t / cfg.chunkMillis()) + 1) * cfg.chunkMillis();
    }

    private void set(double t, double x, double y, double z) {
        lastT = t;
        lastX = x;
        lastY = y;
        lastZ = z;
    }

    private void append(double x, double y, double z) {
        if (count * 3 + 3 > buf.length) emit();   // never: the boundary comes first
        buf[count * 3] = AccelChunk.toCounts(x, WatchConfig.COUNTS_PER_G);
        buf[count * 3 + 1] = AccelChunk.toCounts(y, WatchConfig.COUNTS_PER_G);
        buf[count * 3 + 2] = AccelChunk.toCounts(z, WatchConfig.COUNTS_PER_G);
        count++;
    }

    private void emit() {
        if (count == 0) return;
        sink.chunk(new AccelChunk(Math.round(firstT), cfg.rateHz, WatchConfig.COUNTS_PER_G,
                java.util.Arrays.copyOf(buf, count * 3)));
        count = 0;
    }
}
