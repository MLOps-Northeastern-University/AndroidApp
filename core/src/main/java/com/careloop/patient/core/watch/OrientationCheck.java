package com.careloop.patient.core.watch;

/**
 * The orientation check: the mean gravity of a held pose, in the phone's axes and in the model's, and what the
 * server's wear-bout rule (MLModel data_pipeline.sensor.is_turned_round) would decide from it. That rule calls a bout
 * "turned round", and flips X and Y, when the mean along-arm (X) reading is above 0 g, with no margin, so a hand
 * resting near level decides on noise.
 */
public final class OrientationCheck {
    private OrientationCheck() {}

    /** The server's rule, exactly: an along-arm mean above 0 g is a watch strapped on turned round. */
    public static boolean turnedRound(double alongArmMeanG) { return alongArmMeanG > 0; }

    /** Adds up one pose's samples (phone axes, in g). */
    public static final class Pose {
        private double sx, sy, sz;
        private int n;

        public void add(double x, double y, double z) {
            sx += x;
            sy += y;
            sz += z;
            n++;
        }

        public int samples() { return n; }

        /** Mean g in the phone's axes. Zeros with no samples. */
        public double[] phoneMean() {
            return n == 0 ? new double[3] : new double[]{sx / n, sy / n, sz / n};
        }

        /** Mean g in the model's axes. */
        public double[] modelMean(AxisRemap remap) {
            double[] p = phoneMean();
            return remap.apply(p[0], p[1], p[2]);
        }

        /** What the server would decide for a bout of this pose. */
        public boolean serverSaysTurned(AxisRemap remap) { return turnedRound(modelMean(remap)[0]); }
    }
}
