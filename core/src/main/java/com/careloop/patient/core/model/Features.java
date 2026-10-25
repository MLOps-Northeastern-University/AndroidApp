package com.careloop.patient.core.model;

import com.careloop.patient.core.reading.Metric;
import com.careloop.patient.core.reading.Reading;
import com.careloop.patient.core.watch.HourFeatures;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The model inputs this app can compute (feature spec versions 2 and 3). Feature code is app code: a model
 * that needs a name not listed here waits for an app release, and the phone reports it as unsupported.
 *
 * Spec 2:
 * <ul>
 *   <li>glucose_last: the newest glucose value of the last 3 hours, mg/dL.</li>
 *   <li>glucose_slope_30m: least-squares slope of the glucose values in the 30 minutes up to the newest
 *       one, mg/dL per minute; 0 with fewer than 2 values.</li>
 *   <li>steps_60m: steps in the 15-minute buckets that ended in the last 60 minutes.</li>
 *   <li>hr_avg_60m: average heart rate of the buckets that ended in the last 60 minutes, weighted by
 *       sample count, bpm.</li>
 *   <li>minutes_since_meal: minutes since the newest glucose reading tagged after_meal, capped at 720;
 *       720 when there is none in the last 12 hours.</li>
 * </ul>
 * A required value that is missing (no glucose in 3 hours, no heart rate in 60 minutes, no steps source at
 * all) means the model is not run, rather than run on made-up numbers. With a steps source, an hour with no
 * buckets is 0 steps.
 *
 * Spec 3 (Parkinson's, single wrist): MLModel's hourly wrist features over the last 60 minutes of watch movement,
 * {@link HourFeatures#NAMES}, computed by {@link HourFeatures} from the 1-second epochs of each chunk. The phone
 * filters each chunk on its own, so values differ from one hourly filter pass only around chunk edges. With under a
 * minute of watch data in the hour (or no movement at all, which leaves tremor_ratio undefined) the model is not run.
 */
public final class Features {
    private Features() {}

    public static final Set<Integer> SUPPORTED_SPECS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(2, 3)));
    public static final List<String> SPEC_2 = Collections.unmodifiableList(Arrays.asList(
            "glucose_last", "glucose_slope_30m", "steps_60m", "hr_avg_60m", "minutes_since_meal"));
    public static final List<String> SPEC_3 = HourFeatures.NAMES;
    public static final List<String> NAMES;
    static {
        List<String> all = new ArrayList<>(SPEC_2);
        all.addAll(SPEC_3);
        NAMES = Collections.unmodifiableList(all);
    }
    static final int MEAL_CAP_MIN = 720;

    public static boolean supports(Collection<String> names) {
        return names != null && !names.isEmpty() && NAMES.containsAll(names);
    }

    /** The inputs in the model's order, or null when one of them cannot be computed now. */
    public static float[] compute(List<String> names, List<Reading> recent, Instant now) {
        return compute(names, recent, now, Collections.<String>emptySet());
    }

    /** As above; {@code noSource} names the metrics with no source at all, whose inputs are missing, not 0. */
    public static float[] compute(List<String> names, List<Reading> recent, Instant now, Set<String> noSource) {
        return compute(names, recent, now, noSource, null);
    }

    /** As above, with the spec 3 wrist features of the last hour in {@link #SPEC_3} order, or null without them. */
    public static float[] compute(List<String> names, List<Reading> recent, Instant now, Set<String> noSource,
                                  double[] wristHour) {
        float[] out = new float[names.size()];
        for (int i = 0; i < names.size(); i++) {
            int w = SPEC_3.indexOf(names.get(i));
            Double v = w < 0 ? value(names.get(i), recent, now, noSource)
                    : wristHour == null || Double.isNaN(wristHour[w]) ? null : wristHour[w];
            if (v == null) return null;
            out[i] = (float) (double) v;
        }
        return out;
    }

    /** True when the model reads the wrist, so the phone has to summarise the last hour of watch data. */
    public static boolean needsWrist(Collection<String> names) {
        for (String n : names) if (SPEC_3.contains(n)) return true;
        return false;
    }

    static Double value(String name, List<Reading> recent, Instant now) {
        return value(name, recent, now, Collections.<String>emptySet());
    }

    static Double value(String name, List<Reading> recent, Instant now, Set<String> noSource) {
        switch (name) {
            case "glucose_last": {
                Reading g = newest(recent, Metric.BLOOD_GLUCOSE, now.minus(Duration.ofHours(3)), now);
                return g == null ? null : g.value();
            }
            case "glucose_slope_30m": return glucoseSlope(recent, now);
            case "steps_60m": {
                if (noSource.contains(Metric.STEPS)) return null;   // not "sitting still": nothing to tell
                double sum = 0;
                for (Reading r : recent) {
                    if (Metric.STEPS.equals(r.metric) && within(r.time, now.minus(Duration.ofMinutes(60)), now)) sum += r.value();
                }
                return sum;
            }
            case "hr_avg_60m": {
                double sum = 0;
                long n = 0;
                for (Reading r : recent) {
                    if (!Metric.HEART_RATE.equals(r.metric) || !within(r.time, now.minus(Duration.ofMinutes(60)), now)) continue;
                    long c = r.count() == null ? 1 : r.count();
                    sum += r.value() * c;
                    n += c;
                }
                return n == 0 ? null : sum / n;
            }
            case "minutes_since_meal": {
                Instant newest = null;
                for (Reading r : recent) {
                    if (Metric.BLOOD_GLUCOSE.equals(r.metric) && "after_meal".equals(r.meal())
                            && within(r.time, now.minus(Duration.ofMinutes(MEAL_CAP_MIN)), now)
                            && (newest == null || r.time.isAfter(newest))) {
                        newest = r.time;
                    }
                }
                if (newest == null) return (double) MEAL_CAP_MIN;
                return (double) Math.min(MEAL_CAP_MIN, Duration.between(newest, now).toMinutes());
            }
            default: return null;
        }
    }

    private static boolean within(Instant t, Instant fromExclusive, Instant toInclusive) {
        return t != null && t.isAfter(fromExclusive) && !t.isAfter(toInclusive);
    }

    private static Reading newest(List<Reading> recent, String metric, Instant from, Instant to) {
        Reading best = null;
        for (Reading r : recent) {
            if (metric.equals(r.metric) && within(r.time, from, to) && r.value() != null
                    && (best == null || r.time.isAfter(best.time))) {
                best = r;
            }
        }
        return best;
    }

    private static Double glucoseSlope(List<Reading> recent, Instant now) {
        Reading last = newest(recent, Metric.BLOOD_GLUCOSE, now.minus(Duration.ofHours(3)), now);
        if (last == null) return null;
        List<double[]> pts = new ArrayList<>();
        Instant from = last.time.minus(Duration.ofMinutes(30));
        for (Reading r : recent) {
            if (Metric.BLOOD_GLUCOSE.equals(r.metric) && r.value() != null && !r.time.isBefore(from) && !r.time.isAfter(last.time)) {
                pts.add(new double[] {(r.time.getEpochSecond() - last.time.getEpochSecond()) / 60.0, r.value()});
            }
        }
        if (pts.size() < 2) return 0.0;
        double mx = 0, my = 0;
        for (double[] p : pts) { mx += p[0]; my += p[1]; }
        mx /= pts.size();
        my /= pts.size();
        double num = 0, den = 0;
        for (double[] p : pts) { num += (p[0] - mx) * (p[1] - my); den += (p[0] - mx) * (p[0] - mx); }
        return den == 0 ? 0.0 : num / den;
    }
}
