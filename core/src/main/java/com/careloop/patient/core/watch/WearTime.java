package com.careloop.patient.core.watch;

/**
 * Whether the watch was worn during a chunk, from its movement alone. MLModel's cleaning rule also needs the
 * sensor's temperature, which a watch app cannot read, so here a chunk is not worn when more than 95% of its
 * seconds are still (the pipeline's nonwear_min_still_fraction). A second is still when its magnitude stays within
 * 0.01 g (the pipeline's still_threshold_g) of that second's mean, on average. The server can apply the full rule
 * to the raw samples.
 */
public final class WearTime {
    public static final double STILL_G = 0.01;
    public static final double NOT_WORN_STILL_FRACTION = 0.95;

    private WearTime() {}

    /** The share of whole seconds in the chunk that are still, from 0 to 1. A chunk under a second is still. */
    public static double stillFraction(AccelChunk c) {
        int perSecond = c.rateHz;
        int seconds = c.samples() / perSecond;
        if (seconds == 0) return 1.0;
        int still = 0;
        double[] mag = new double[perSecond];
        for (int s = 0; s < seconds; s++) {
            double mean = 0;
            for (int k = 0; k < perSecond; k++) {
                int i = s * perSecond + k;
                double x = c.g(i, 0), y = c.g(i, 1), z = c.g(i, 2);
                mag[k] = Math.sqrt(x * x + y * y + z * z);
                mean += mag[k];
            }
            mean /= perSecond;
            double dev = 0;
            for (int k = 0; k < perSecond; k++) dev += Math.abs(mag[k] - mean);
            if (dev / perSecond < STILL_G) still++;
        }
        return still / (double) seconds;
    }

    /** The minutes of the chunk the watch was worn: all of them, or none. */
    public static int wornMinutes(AccelChunk c) {
        if (stillFraction(c) > NOT_WORN_STILL_FRACTION) return 0;
        return (int) Math.round((c.endMs() - c.startMs) / 60_000.0);
    }
}
