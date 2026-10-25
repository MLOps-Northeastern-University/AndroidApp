package com.careloop.patient.core.watch;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * MLModel's single-wrist movement and tremor features (Data_Pipeline/scripts/features.py, compute_hour_features),
 * in Java, for feature spec 3. The magnitude of the clipped samples goes through two zero-phase 4th-order
 * Butterworth band-passes, 0.1-3 Hz (movement) and 4-8 Hz (tremor), as scipy's {@code sosfiltfilt} does it (odd
 * padding of 27 samples, steady-state start). The absolute values are averaged per 1-second epoch, and the epochs
 * are summarised: mean, population standard deviation, 95th percentile (numpy's linear rule), the share of still
 * epochs (movement under 0.01 g), and tremor over movement.
 *
 * The filter coefficients are scipy's {@code butter(4, band, btype="band", fs=100, output="sos")} and
 * {@code sosfilt_zi}, written out, so this works at 100 Hz only, the rate the model was trained on. WatchTest
 * checks the results against values from MLModel's own code (core/src/test/resources/watch/).
 */
public final class HourFeatures {
    public static final int RATE_HZ = 100;
    public static final double CLIP_G = 8.0;
    public static final double STILL_G = 0.01;
    /** Hours with less valid data than this are not used (the pipeline's min_valid_seconds). */
    public static final int MIN_SECONDS = 60;
    public static final List<String> NAMES = Collections.unmodifiableList(Arrays.asList(
            "move_mean", "move_std", "move_p95", "still_fraction", "tremor_mean", "tremor_p95", "tremor_ratio"));

    private static final int PADLEN = 27;
    private static final double[][] MOVEMENT_SOS = {
            {5.488399837681678e-05, 0.00010976799675363356, 5.488399837681678e-05, 1.0, -1.6947820450057764, 0.7219235752617685},
            {1.0, 2.0, 1.0, 1.0, -1.8416685962850377, 0.8742967271493516},
            {1.0, -2.0, 1.0, 1.0, -1.9878593179724922, 0.9879034562809684},
            {1.0, -2.0, 1.0, 1.0, -1.9953939954966233, 0.9954340788886344},
    };
    private static final double[][] MOVEMENT_ZI = {
            {0.008033679595372649, -0.005784440749954976},
            {0.9835175602613064, -0.8588694251139806},
            {-0.9916061238559295, 0.991606123855919},
            {-0.0, 0.0},
    };
    private static final double[][] TREMOR_SOS = {
            {0.00018321602336960965, 0.0003664320467392193, 0.00018321602336960965, 1.0, -1.6192337089544035, 0.7663827458018754},
            {1.0, 2.0, 1.0, 1.0, -1.7313607922164544, 0.8172603866541911},
            {1.0, -2.0, 1.0, 1.0, -1.6603009703474665, 0.8832897061819205},
            {1.0, -2.0, 1.0, 1.0, -1.8717175743579564, 0.9353684608404726},
    };
    private static final double[][] TREMOR_ZI = {
            {0.0047972045704674626, -0.0036336923865834523},
            {0.22693781494321555, -0.1845571662533323},
            {-0.23191823553705246, 0.23191823553705246},
            {-0.0, 0.0},
    };

    private HourFeatures() {}

    /** Per-second movement and tremor (mean absolute band-passed magnitude, g), the step before the summary. */
    public static final class Epochs {
        public final double[] move;
        public final double[] tremor;

        public Epochs(double[] move, double[] tremor) {
            this.move = move;
            this.tremor = tremor;
        }
    }

    /** The epochs of one stretch of samples in g, at {@link #RATE_HZ}; null when it is too short to filter. */
    public static Epochs epochs(double[] x, double[] y, double[] z) {
        int n = x.length;
        if (n <= PADLEN || y.length != n || z.length != n) return null;
        double[] mag = new double[n];
        for (int i = 0; i < n; i++) {
            double a = clip(x[i]), b = clip(y[i]), c = clip(z[i]);
            mag[i] = Math.sqrt(a * a + b * b + c * c);
        }
        double[] move = filtfilt(MOVEMENT_SOS, MOVEMENT_ZI, mag);
        double[] tremor = filtfilt(TREMOR_SOS, TREMOR_ZI, mag);
        int epochs = n / RATE_HZ;
        double[] me = new double[epochs], te = new double[epochs];
        for (int e = 0; e < epochs; e++) {
            double sm = 0, st = 0;
            for (int k = e * RATE_HZ; k < (e + 1) * RATE_HZ; k++) {
                sm += Math.abs(move[k]);
                st += Math.abs(tremor[k]);
            }
            me[e] = sm / RATE_HZ;
            te[e] = st / RATE_HZ;
        }
        return new Epochs(me, te);
    }

    /** The epochs of one chunk; null when it is not at {@link #RATE_HZ} or too short. */
    public static Epochs epochs(AccelChunk c) {
        if (c.rateHz != RATE_HZ) return null;
        int n = c.samples();
        double[] x = new double[n], y = new double[n], z = new double[n];
        for (int i = 0; i < n; i++) {
            x[i] = c.g(i, 0);
            y[i] = c.g(i, 1);
            z[i] = c.g(i, 2);
        }
        return epochs(x, y, z);
    }

    /** The seven features in {@link #NAMES} order, or null with under {@link #MIN_SECONDS} epochs. */
    public static double[] summarise(double[] move, double[] tremor) {
        int n = move.length;
        if (n < MIN_SECONDS || tremor.length != n) return null;
        double moveMean = mean(move), tremorMean = mean(tremor);
        int still = 0;
        for (double m : move) if (m < STILL_G) still++;
        return new double[]{
                moveMean, std(move, moveMean), percentile(move, 95), still / (double) n,
                tremorMean, percentile(tremor, 95), moveMean > 0 ? tremorMean / moveMean : Double.NaN};
    }

    /** scipy.signal.sosfiltfilt with padtype "odd" and the default pad length. */
    static double[] filtfilt(double[][] sos, double[][] zi, double[] x) {
        int n = x.length;
        double[] ext = new double[n + 2 * PADLEN];
        for (int i = 0; i < PADLEN; i++) {
            ext[i] = 2 * x[0] - x[PADLEN - i];
            ext[n + PADLEN + i] = 2 * x[n - 1] - x[n - 2 - i];
        }
        System.arraycopy(x, 0, ext, PADLEN, n);
        double[] y = sosfilt(sos, zi, ext, ext[0]);
        reverse(y);
        y = sosfilt(sos, zi, y, y[0]);
        reverse(y);
        return Arrays.copyOfRange(y, PADLEN, PADLEN + n);
    }

    /** Cascaded biquads in transposed direct form II, starting from zi scaled by {@code x0}. */
    private static double[] sosfilt(double[][] sos, double[][] zi, double[] x, double x0) {
        double[] y = x.clone();
        for (int s = 0; s < sos.length; s++) {
            double b0 = sos[s][0], b1 = sos[s][1], b2 = sos[s][2], a1 = sos[s][4], a2 = sos[s][5];
            double z0 = zi[s][0] * x0, z1 = zi[s][1] * x0;
            for (int i = 0; i < y.length; i++) {
                double in = y[i];
                double out = b0 * in + z0;
                z0 = b1 * in - a1 * out + z1;
                z1 = b2 * in - a2 * out;
                y[i] = out;
            }
        }
        return y;
    }

    private static double clip(double g) {
        return Math.max(-CLIP_G, Math.min(CLIP_G, g));
    }

    private static void reverse(double[] a) {
        for (int i = 0, j = a.length - 1; i < j; i++, j--) {
            double t = a[i];
            a[i] = a[j];
            a[j] = t;
        }
    }

    private static double mean(double[] a) {
        double s = 0;
        for (double v : a) s += v;
        return s / a.length;
    }

    private static double std(double[] a, double mean) {
        double s = 0;
        for (double v : a) s += (v - mean) * (v - mean);
        return Math.sqrt(s / a.length);
    }

    /** numpy.percentile's default (linear) rule. */
    private static double percentile(double[] a, double p) {
        double[] s = a.clone();
        Arrays.sort(s);
        double idx = (s.length - 1) * p / 100.0;
        int lo = (int) Math.floor(idx), hi = Math.min(s.length - 1, lo + 1);
        return s[lo] + (s[hi] - s[lo]) * (idx - lo);
    }
}
