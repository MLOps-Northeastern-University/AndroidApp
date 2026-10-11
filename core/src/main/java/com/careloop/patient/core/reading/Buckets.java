package com.careloop.patient.core.reading;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Dense data (heart rate, steps) goes up in 15-minute buckets aligned to the clock in UTC. */
public final class Buckets {
    private Buckets() {}

    public static final Duration SIZE = Duration.ofMinutes(15);

    public static Instant start(Instant t) {
        long s = SIZE.getSeconds();
        return Instant.ofEpochSecond(Math.floorDiv(t.getEpochSecond(), s) * s);
    }

    /** A heart-rate sample from Health Connect. */
    public static final class HrSample {
        public final Instant time;
        public final long bpm;
        public final String source;
        public HrSample(Instant time, long bpm, String source) {
            this.time = time;
            this.bpm = bpm;
            this.source = source;
        }
    }

    /**
     * Heart-rate buckets with average, minimum, maximum, and count. Only buckets that have ended by
     * {@code now} are returned, so an uploaded bucket never changes later. The source is the app with
     * the most samples in the bucket.
     */
    public static List<Reading> heartRate(List<HrSample> samples, Instant now) {
        Map<Instant, List<HrSample>> by = new TreeMap<>();
        for (HrSample s : samples) by.computeIfAbsent(start(s.time), k -> new ArrayList<>()).add(s);
        List<Reading> out = new ArrayList<>();
        for (Map.Entry<Instant, List<HrSample>> e : by.entrySet()) {
            Instant start = e.getKey();
            Instant end = start.plus(SIZE);
            if (end.isAfter(now)) continue;
            List<HrSample> b = e.getValue();
            long sum = 0, min = Long.MAX_VALUE, max = Long.MIN_VALUE;
            Map<String, Integer> sources = new TreeMap<>();
            for (HrSample s : b) {
                sum += s.bpm;
                min = Math.min(min, s.bpm);
                max = Math.max(max, s.bpm);
                if (s.source != null) sources.merge(s.source, 1, Integer::sum);
            }
            String source = null;
            int best = -1;
            for (Map.Entry<String, Integer> se : sources.entrySet()) {
                if (se.getValue() > best) { best = se.getValue(); source = se.getKey(); }
            }
            out.add(Reading.heartRateBucket(ClientIds.forDevice(Metric.HEART_RATE, start.toString()), start, end,
                    (double) sum / b.size(), min, max, b.size(), source));
        }
        return Collections.unmodifiableList(out);
    }

    /** A steps bucket, from Health Connect's de-duplicated 15-minute totals. Empty and unfinished buckets are left out. */
    public static Reading steps(Instant start, Instant end, long steps, String source, Instant now) {
        if (steps <= 0 || end.isAfter(now)) return null;
        return Reading.stepsBucket(ClientIds.forDevice(Metric.STEPS, start.toString()), start, end, steps, source);
    }
}
