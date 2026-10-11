package com.careloop.patient.core;

import java.util.ArrayList;
import java.util.List;

public final class SleepStats {
    public static final int STAGE_UNKNOWN = 0;
    public static final int STAGE_AWAKE = 1;
    public static final int STAGE_ASLEEP = 2;

    public static final class Segment {
        public final long startSec;
        public final long endSec;
        public final int stage;
        public Segment(long startSec, long endSec, int stage) {
            this.startSec = startSec; this.endSec = endSec; this.stage = stage;
        }
    }

    public final int asleepMinutes;
    public final Integer wakeCount;   // null when the session has no stage data

    private SleepStats(int asleepMinutes, Integer wakeCount) {
        this.asleepMinutes = asleepMinutes;
        this.wakeCount = wakeCount;
    }

    /**
     * No stages: whole session counts as asleep, wakeCount null.
     * With stages: asleep = sum of ASLEEP segments. A wake-up is an AWAKE segment of 60 s or more
     * that lies between the first ASLEEP start and the last ASLEEP end.
     */
    public static SleepStats compute(long sessionStartSec, long sessionEndSec, List<Segment> segments) {
        if (segments == null || segments.isEmpty()) {
            return new SleepStats((int) Math.max(0L, (sessionEndSec - sessionStartSec) / 60L), null);
        }
        List<Segment> s = new ArrayList<>(segments);
        s.sort((x, y) -> Long.compare(x.startSec, y.startSec));
        long asleepSec = 0L;
        long firstAsleep = Long.MAX_VALUE;
        long lastAsleepEnd = Long.MIN_VALUE;
        for (Segment g : s) {
            if (g.stage == STAGE_ASLEEP) {
                asleepSec += Math.max(0L, g.endSec - g.startSec);
                firstAsleep = Math.min(firstAsleep, g.startSec);
                lastAsleepEnd = Math.max(lastAsleepEnd, g.endSec);
            }
        }
        int wakes = 0;
        for (Segment g : s) {
            if (g.stage == STAGE_AWAKE && (g.endSec - g.startSec) >= 60L
                    && g.startSec >= firstAsleep && g.endSec <= lastAsleepEnd) {
                wakes++;
            }
        }
        return new SleepStats((int) (asleepSec / 60L), wakes);
    }
}
