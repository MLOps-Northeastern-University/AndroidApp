package com.careloop.patient.core.reading;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** The Today screen's data check: says what is missing, for the patient's pack metrics only. */
public final class DataCheck {
    private DataCheck() {}

    public static final String HC_UNAVAILABLE = "HC_UNAVAILABLE";
    public static final String PERMISSION_OFF = "PERMISSION_OFF";            // one per metric
    public static final String BACKGROUND_OFF = "BACKGROUND_OFF";
    public static final String BATTERY_RESTRICTED = "BATTERY_RESTRICTED";
    public static final String WATCH_SILENT = "WATCH_SILENT";
    public static final String NO_WATCH_MOVEMENT = "NO_WATCH_MOVEMENT";   // the plan records the watch, and none came

    /** Metrics a watch or phone sends by itself. Glucose, blood pressure, and weight often come from manual entry. */
    public static final Set<String> WEARABLE = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            Metric.STEPS, Metric.HEART_RATE, Metric.SLEEP_SESSION, Metric.RESTING_HEART_RATE,
            Metric.OXYGEN_SATURATION, Metric.RESPIRATORY_RATE)));

    public static final Duration SILENT_AFTER = Duration.ofHours(24);
    /** Watch chunks come every 10 minutes while it records; two hours with none means it is off or out of reach. */
    public static final Duration WATCH_MOVEMENT_SILENT_AFTER = Duration.ofHours(2);

    public static final class Problem {
        public final String code;
        public final String metric;   // for PERMISSION_OFF, else null
        Problem(String code, String metric) {
            this.code = code;
            this.metric = metric;
        }
        @Override public String toString() { return metric == null ? code : code + ":" + metric; }
    }

    public static final class Inputs {
        public boolean hcAvailable = true;
        public Collection<String> packMetrics = Collections.emptyList();
        public Collection<String> granted = Collections.emptyList();
        public boolean backgroundGranted = true;
        public boolean backgroundRestricted;
        public Instant lastWearableReading;   // newest reading of a WEARABLE metric, or null
        public boolean watchWanted;           // the plan records the watch's wrist movement
        public boolean watchRecordingNow;     // inside the plan's recording hours, for long enough to expect data
        public Instant lastWatchChunk;        // end of the newest chunk from the watch, or null
        public Instant now;
    }

    /** Problems, most important first. Empty means the data looks fine. */
    public static List<Problem> find(Inputs in) {
        List<Problem> out = new ArrayList<>();
        if (!in.hcAvailable) {
            out.add(new Problem(HC_UNAVAILABLE, null));
            return out;
        }
        Set<String> granted = new HashSet<>();
        for (String g : in.granted) granted.add(Metric.normalize(g));
        boolean wearableGranted = false;
        for (String raw : new java.util.LinkedHashSet<>(in.packMetrics)) {
            String m = Metric.normalize(raw);
            if (!granted.contains(m)) out.add(new Problem(PERMISSION_OFF, m));
            else if (WEARABLE.contains(m)) wearableGranted = true;
        }
        if (wearableGranted && (in.lastWearableReading == null
                || Duration.between(in.lastWearableReading, in.now).compareTo(SILENT_AFTER) >= 0)) {
            out.add(new Problem(WATCH_SILENT, null));
        }
        if (in.watchWanted && in.watchRecordingNow && (in.lastWatchChunk == null
                || Duration.between(in.lastWatchChunk, in.now).compareTo(WATCH_MOVEMENT_SILENT_AFTER) >= 0)) {
            out.add(new Problem(NO_WATCH_MOVEMENT, null));
        }
        if (!in.backgroundGranted) out.add(new Problem(BACKGROUND_OFF, null));
        if (in.backgroundRestricted) out.add(new Problem(BATTERY_RESTRICTED, null));
        return out;
    }
}
