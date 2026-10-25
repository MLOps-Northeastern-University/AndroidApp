package com.careloop.patient.core.watch;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Locale;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * A stretch of wrist movement at a fixed rate: X, Y, and Z in g, kept as int16 counts ({@code countsPerG} counts
 * a g). These are the bytes the watch sends, the phone keeps (sealed) and uploads, and the server stores: raw
 * samples, so the server runs the same feature code as training. Layout, little-endian, then gzip:
 *
 * <pre>
 *   "CLA1"                 4 bytes
 *   start                  int64, epoch milliseconds of the first sample
 *   rate                   int16, samples a second
 *   counts per g           int16
 *   samples                int32
 *   x, y, z per sample     int16 each
 * </pre>
 */
public final class AccelChunk {
    private static final byte[] MAGIC = {'C', 'L', 'A', '1'};
    private static final int HEADER = 4 + 8 + 2 + 2 + 4;
    /** An hour at 200 Hz: more than any chunk the app makes, so a bigger one is a broken file. */
    public static final int MAX_SAMPLES = 200 * 3600;

    public final long startMs;
    public final int rateHz;
    public final int countsPerG;
    private final short[] xyz;   // x0, y0, z0, x1, ...

    public AccelChunk(long startMs, int rateHz, int countsPerG, short[] xyz) {
        if (rateHz <= 0 || countsPerG <= 0 || xyz.length % 3 != 0 || xyz.length / 3 > MAX_SAMPLES) {
            throw new IllegalArgumentException("not a chunk");
        }
        this.startMs = startMs;
        this.rateHz = rateHz;
        this.countsPerG = countsPerG;
        this.xyz = xyz;
    }

    /** One axis in g, as int16 counts: clipped to the sensor range first, as the pipeline clips. */
    public static short toCounts(double g, int countsPerG) {
        double clipped = Math.max(-WatchConfig.RANGE_G, Math.min(WatchConfig.RANGE_G, g));
        long c = Math.round(clipped * countsPerG);
        return (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, c));
    }

    public int samples() { return xyz.length / 3; }

    /** The end, exclusive: the time the sample after the last would have. */
    public long endMs() { return startMs + Math.round(samples() * 1000.0 / rateHz); }

    /** Sample {@code i}, axis 0, 1, or 2 (x, y, z), in g. */
    public double g(int i, int axis) { return xyz[i * 3 + axis] / (double) countsPerG; }

    /** The same chunk always gets the same id, so a chunk the watch sends again replaces the waiting one. */
    public String clientId() {
        return String.format(Locale.ROOT, "watch:%d:%d:%d", startMs, rateHz, samples());
    }

    public byte[] encode() {
        ByteBuffer b = ByteBuffer.allocate(HEADER + xyz.length * 2).order(ByteOrder.LITTLE_ENDIAN);
        b.put(MAGIC).putLong(startMs).putShort((short) rateHz).putShort((short) countsPerG).putInt(samples());
        for (short s : xyz) b.putShort(s);
        ByteArrayOutputStream out = new ByteArrayOutputStream(b.capacity() / 2);
        try (GZIPOutputStream gz = new GZIPOutputStream(out)) {
            gz.write(b.array());
        } catch (IOException e) {
            throw new IllegalStateException(e);   // memory streams do not fail
        }
        return out.toByteArray();
    }

    /** Reads a chunk, or throws IOException for bytes that are not a whole, sound chunk. */
    public static AccelChunk decode(byte[] gzipped) throws IOException {
        byte[] raw = gunzip(gzipped, HEADER + MAX_SAMPLES * 6);
        if (raw.length < HEADER) throw new IOException("short chunk");
        ByteBuffer b = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
        byte[] magic = new byte[4];
        b.get(magic);
        if (!Arrays.equals(magic, MAGIC)) throw new IOException("not a chunk");
        long start = b.getLong();
        int rate = b.getShort();
        int counts = b.getShort();
        int n = b.getInt();
        if (rate <= 0 || counts <= 0 || n < 0 || n > MAX_SAMPLES || raw.length != HEADER + n * 6) {
            throw new IOException("bad chunk header");
        }
        short[] xyz = new short[n * 3];
        b.asShortBuffer().get(xyz);
        return new AccelChunk(start, rate, counts, xyz);
    }

    private static byte[] gunzip(byte[] in, int limit) throws IOException {
        try (InputStream gz = new GZIPInputStream(new ByteArrayInputStream(in))) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[16 * 1024];
            int n;
            while ((n = gz.read(buf)) != -1) {
                out.write(buf, 0, n);
                if (out.size() > limit) throw new IOException("chunk too large");
            }
            return out.toByteArray();
        }
    }

    public static String sha256(byte[] b) {
        try {
            StringBuilder sb = new StringBuilder();
            for (byte x : MessageDigest.getInstance("SHA-256").digest(b)) sb.append(String.format(Locale.ROOT, "%02x", x));
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
