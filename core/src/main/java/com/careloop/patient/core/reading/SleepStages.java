package com.careloop.patient.core.reading;

import java.util.ArrayList;
import java.util.List;

/** Minutes in each sleep stage for one session, and the number of wake-ups, as the contract sends them. */
public final class SleepStages {
    public static final int DEEP = 1;
    public static final int LIGHT = 2;    // also used for "sleeping" with no detail
    public static final int REM = 3;
    public static final int AWAKE = 4;
    public static final int UNKNOWN = 0;

    public static final class Segment {
        public final long startSec;
        public final long endSec;
        public final int stage;
        public Segment(long startSec, long endSec, int stage) {
            this.startSec = startSec;
            this.endSec = endSec;
            this.stage = stage;
        }
    }

    public final int deepMin;
    public final int lightMin;
    public final int remMin;
    public final int awakeMin;
    public final Integer wakeCount;   // null when the session has no stage data

    private SleepStages(int deepMin, int lightMin, int remMin, int awakeMin, Integer wakeCount) {
        this.deepMin = deepMin;
        this.lightMin = lightMin;
        this.remMin = remMin;
        this.awakeMin = awakeMin;
        this.wakeCount = wakeCount;
    }

    /**
     * With no stages, the whole session counts as light sleep and the wake count is unknown. With stages,
     * a wake-up is an awake segment of 60 seconds or more between the first and last asleep segment.
     */
    public static SleepStages compute(long sessionStartSec, long sessionEndSec, List<Segment> segments) {
        if (segments == null || segments.isEmpty()) {
            return new SleepStages(0, (int) Math.max(0L, (sessionEndSec - sessionStartSec) / 60L), 0, 0, null);
        }
        List<Segment> s = new ArrayList<>(segments);
        s.sort((a, b) -> Long.compare(a.startSec, b.startSec));
        long deep = 0, light = 0, rem = 0, awake = 0;
        long firstAsleep = Long.MAX_VALUE, lastAsleepEnd = Long.MIN_VALUE;
        for (Segment g : s) {
            long len = Math.max(0L, g.endSec - g.startSec);
            switch (g.stage) {
                case DEEP: deep += len; break;
                case LIGHT: light += len; break;
                case REM: rem += len; break;
                case AWAKE: awake += len; break;
                default: break;
            }
            if (g.stage == DEEP || g.stage == LIGHT || g.stage == REM) {
                firstAsleep = Math.min(firstAsleep, g.startSec);
                lastAsleepEnd = Math.max(lastAsleepEnd, g.endSec);
            }
        }
        int wakes = 0;
        for (Segment g : s) {
            if (g.stage == AWAKE && g.endSec - g.startSec >= 60L && g.startSec >= firstAsleep && g.endSec <= lastAsleepEnd) {
                wakes++;
            }
        }
        return new SleepStages((int) (deep / 60), (int) (light / 60), (int) (rem / 60), (int) (awake / 60), wakes);
    }

    public int asleepMin() { return deepMin + lightMin + remMin; }
}
