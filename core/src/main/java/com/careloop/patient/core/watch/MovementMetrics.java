package com.careloop.patient.core.watch;

/**
 * Live movement numbers for the demo screen, on the phone only: nothing here is sent anywhere or fed to a model.
 * Accelerometer events (g) go onto a 100 Hz grid by straight lines between neighbours; a gap over
 * {@link #MAX_GAP_MS} empties the window instead of being filled in. Each axis is band-passed 0.5 to 8 Hz (a 2nd order
 * Butterworth high-pass and low-pass in a row). Every second, over the last {@link #WINDOW_S} seconds:
 * <ul>
 *   <li>power of the band-passed signal (g², the three axes added) at 1 to 4 Hz and at 4 to 8 Hz, and their ratio;</li>
 *   <li>spectral entropy over 0.5 to 8 Hz, from 0 (one tone) to 1 (flat);</li>
 *   <li>gyro RMS (rad/s) from the latest gyroscope reading at each sample;</li>
 *   <li>jerk RMS (g/s) from the raw acceleration's sample-to-sample change;</li>
 *   <li>a relative movement index, 0 to 100: the band-passed RMS, with 0.2 g RMS as 100. It compares one moment with
 *       another on one phone. It is not a measurement of any condition.</li>
 * </ul>
 * Not thread-safe: one sensor thread calls it.
 */
public final class MovementMetrics {
    public static final int RATE_HZ = 100;
    public static final int WINDOW_S = 4;
    public static final long MAX_GAP_MS = 50;
    /** The first results wait for the filters to settle. */
    private static final int WARMUP_SAMPLES = WINDOW_S * RATE_HZ + 2 * RATE_HZ;
    private static final int N = WINDOW_S * RATE_HZ;
    private static final double BAND_LOW_HZ = 0.5, BAND_HIGH_HZ = 8, SPLIT_HZ = 4, TREMOR_FROM_HZ = 1;
    private static final double FULL_SCALE_RMS_G = 0.2;

    public static final class Result {
        public final long tMs;
        public final double lowPower, highPower, ratio, entropy, gyroRms, jerkRms, bandRms, index;

        Result(long tMs, double lowPower, double highPower, double entropy, double gyroRms, double jerkRms, double bandRms) {
            this.tMs = tMs;
            this.lowPower = lowPower;
            this.highPower = highPower;
            this.ratio = lowPower + highPower < 1e-9 ? Double.NaN : lowPower / Math.max(highPower, 1e-12);
            this.entropy = entropy;
            this.gyroRms = gyroRms;
            this.jerkRms = jerkRms;
            this.bandRms = bandRms;
            this.index = Math.min(100, 100 * bandRms / FULL_SCALE_RMS_G);
        }
    }

    /** One 2nd order section, Q = 1/sqrt(2). */
    private static final class Biquad {
        private final boolean highPass;
        private final double b0, b1, b2, a1, a2;
        private double z1, z2;
        private boolean primed;

        Biquad(boolean highPass, double hz) {
            this.highPass = highPass;
            double w = 2 * Math.PI * hz / RATE_HZ, cos = Math.cos(w), alpha = Math.sin(w) / (2 * Math.sqrt(0.5));
            double a0 = 1 + alpha;
            double k = highPass ? 1 + cos : 1 - cos;
            b0 = k / 2 / a0;
            b1 = (highPass ? -k : k) / a0;
            b2 = k / 2 / a0;
            a1 = -2 * cos / a0;
            a2 = (1 - alpha) / a0;
        }

        double step(double x) {
            if (!primed) {   // start settled on the first value (gravity), not from a step
                double settled = highPass ? 0 : x;
                z2 = b2 * x - a2 * settled;
                z1 = b1 * x - a1 * settled + z2;
                primed = true;
            }
            double y = b0 * x + z1;
            z1 = b1 * x - a1 * y + z2;
            z2 = b2 * x - a2 * y;
            return y;
        }
    }

    private final Biquad[] high = {new Biquad(true, BAND_LOW_HZ), new Biquad(true, BAND_LOW_HZ), new Biquad(true, BAND_LOW_HZ)};
    private final Biquad[] low = {new Biquad(false, BAND_HIGH_HZ), new Biquad(false, BAND_HIGH_HZ), new Biquad(false, BAND_HIGH_HZ)};
    private final double[][] band = new double[3][N];   // band-passed ring, one row per axis
    private final double[] jerk2 = new double[N];
    private final double[] gyro2 = new double[N];
    private int head;        // next write position in the rings
    private int total;       // samples since the last reset
    private int sinceResult;
    private double lastT = Double.NaN, nextT, lastX, lastY, lastZ;
    private double prevX, prevY, prevZ;
    private double gx, gy, gz;
    private double lastBandMagnitude;

    /** The latest gyroscope reading (rad/s); it is held until the next. */
    public void setGyro(double x, double y, double z) {
        gx = x;
        gy = y;
        gz = z;
    }

    /** The band-passed acceleration magnitude (g) of the newest grid sample, for a live trace. */
    public double lastBandMagnitude() { return lastBandMagnitude; }

    /**
     * One accelerometer event: epoch milliseconds (fractions allowed) and g on each axis. Returns a result when a
     * one-second step finishes with a settled, full window, else null.
     */
    public Result add(double tMs, double x, double y, double z) {
        Result out = null;
        if (Double.isNaN(lastT) || tMs - lastT > MAX_GAP_MS) {
            reset();
            nextT = Math.ceil(tMs / (1000.0 / RATE_HZ)) * (1000.0 / RATE_HZ);
        } else if (tMs <= lastT) {
            return null;
        } else {
            while (nextT <= tMs) {
                double f = (nextT - lastT) / (tMs - lastT);
                Result r = grid(nextT, lastX + f * (x - lastX), lastY + f * (y - lastY), lastZ + f * (z - lastZ));
                if (r != null) out = r;
                nextT += 1000.0 / RATE_HZ;
            }
        }
        lastT = tMs;
        lastX = x;
        lastY = y;
        lastZ = z;
        return out;
    }

    private void reset() {
        head = 0;
        total = 0;
        sinceResult = 0;
        java.util.Arrays.fill(jerk2, 0);
        java.util.Arrays.fill(gyro2, 0);
        for (double[] row : band) java.util.Arrays.fill(row, 0);
        for (int a = 0; a < 3; a++) {
            high[a] = new Biquad(true, BAND_LOW_HZ);
            low[a] = new Biquad(false, BAND_HIGH_HZ);
        }
    }

    private Result grid(double t, double x, double y, double z) {
        double[] v = {x, y, z};
        double mag2 = 0;
        for (int a = 0; a < 3; a++) {
            double b = low[a].step(high[a].step(v[a]));
            band[a][head] = b;
            mag2 += b * b;
        }
        lastBandMagnitude = Math.sqrt(mag2);
        double dx = (x - prevX) * RATE_HZ, dy = (y - prevY) * RATE_HZ, dz = (z - prevZ) * RATE_HZ;
        jerk2[head] = total == 0 ? 0 : dx * dx + dy * dy + dz * dz;
        prevX = x;
        prevY = y;
        prevZ = z;
        gyro2[head] = gx * gx + gy * gy + gz * gz;
        head = (head + 1) % N;
        total++;
        if (++sinceResult < RATE_HZ || total < WARMUP_SAMPLES) return null;
        sinceResult = 0;
        return compute((long) Math.round(t));
    }

    private Result compute(long tMs) {
        // Oldest first: the window is the last N samples, ending just before head.
        double[] w = new double[N];
        double energy = 0;
        for (int i = 0; i < N; i++) {
            w[i] = 0.5 - 0.5 * Math.cos(2 * Math.PI * i / N);   // Hann
            energy += w[i] * w[i];
        }
        double lowP = 0, highP = 0, entropySum = 0;
        double[] psd = new double[(int) (BAND_HIGH_HZ * N / RATE_HZ) + 1];
        int firstBin = (int) Math.ceil(BAND_LOW_HZ * N / RATE_HZ - 1e-9);
        for (int k = firstBin; k < psd.length; k++) {
            double p = 0;
            for (int a = 0; a < 3; a++) {
                double re = 0, im = 0;
                for (int i = 0; i < N; i++) {
                    double s = band[a][(head + i) % N] * w[i];
                    double ang = -2 * Math.PI * k * i / N;
                    re += s * Math.cos(ang);
                    im += s * Math.sin(ang);
                }
                p += 2 * (re * re + im * im) / (N * energy);
            }
            psd[k] = p;
            double hz = k * (double) RATE_HZ / N;
            if (hz >= TREMOR_FROM_HZ && hz < SPLIT_HZ) lowP += p;
            else if (hz >= SPLIT_HZ && hz <= BAND_HIGH_HZ) highP += p;
            entropySum += p;
        }
        double entropy = Double.NaN;
        if (entropySum > 1e-12) {
            double h = 0;
            int bins = 0;
            for (int k = firstBin; k < psd.length; k++, bins++) {
                double q = psd[k] / entropySum;
                if (q > 0) h -= q * Math.log(q);
            }
            entropy = h / Math.log(bins);
        }
        double band2 = 0, j2 = 0, g2 = 0;
        for (int i = 0; i < N; i++) {
            band2 += band[0][i] * band[0][i] + band[1][i] * band[1][i] + band[2][i] * band[2][i];
            j2 += jerk2[i];
            g2 += gyro2[i];
        }
        return new Result(tMs, lowP, highP, entropy, Math.sqrt(g2 / N), Math.sqrt(j2 / N), Math.sqrt(band2 / N));
    }
}
