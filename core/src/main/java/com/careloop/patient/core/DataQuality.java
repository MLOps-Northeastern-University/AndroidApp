package com.careloop.patient.core;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

public final class DataQuality {
    private DataQuality() {}

    public static final String HC_UNAVAILABLE = "HC_UNAVAILABLE";
    public static final String NO_STEPS_PERMISSION = "NO_STEPS_PERMISSION";
    public static final String NO_RECENT_DATA = "NO_RECENT_DATA";
    public static final String WATCH_SILENT = "WATCH_SILENT";
    public static final String BATTERY_RESTRICTED = "BATTERY_RESTRICTED";
    public static final String BACKGROUND_BLOCKED = "BACKGROUND_BLOCKED";

    public static final class Inputs {
        public boolean hcAvailable;
        public boolean stepsGranted;
        public boolean backgroundGranted;
        public boolean backgroundRestricted;
        public Instant lastAnyRecord;     // newest steps or heart-rate record, any source
        public Instant lastWatchRecord;   // newest heart-rate record (watch-only data type)
        public Instant now;
    }

    /** Problems, most important first. Empty list = data looks healthy. */
    public static List<String> findProblems(Inputs in) {
        List<String> out = new ArrayList<>();
        if (!in.hcAvailable) {
            out.add(HC_UNAVAILABLE);
            return out;
        }
        if (!in.stepsGranted) out.add(NO_STEPS_PERMISSION);
        if (in.lastAnyRecord == null || Duration.between(in.lastAnyRecord, in.now).toHours() >= 48) {
            out.add(NO_RECENT_DATA);
        } else if (in.lastWatchRecord == null || Duration.between(in.lastWatchRecord, in.now).toHours() >= 24) {
            out.add(WATCH_SILENT);
        }
        if (in.backgroundRestricted) out.add(BATTERY_RESTRICTED);
        if (!in.backgroundGranted) out.add(BACKGROUND_BLOCKED);
        return out;
    }
}
