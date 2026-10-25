package com.careloop.patient.core.watch;

import com.careloop.patient.core.json.Js;

import org.json.JSONException;
import org.json.JSONObject;

import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeParseException;

/**
 * How the watch records wrist movement. The care plan may set it ({@code settings.watch}); until the Backend sends
 * it, the defaults apply, and a field that is missing or out of range keeps its default.
 *
 * The defaults are the training data's, so MLModel's filters and features apply with no resampling: the COPS
 * dataset was recorded at 100 Hz, in g, with a range of 8 g. Chunks are 10 minutes, the portal's symptom
 * interval, and the watch records in waking hours (06:00 to 23:00), the portal's wear window. The wrist is the
 * side the condition affects most, until the care team sets left or right.
 */
public final class WatchConfig {
    public static final int DEFAULT_RATE_HZ = 100;
    public static final int DEFAULT_CHUNK_MINUTES = 10;
    public static final LocalTime DEFAULT_FROM = LocalTime.of(6, 0);
    public static final LocalTime DEFAULT_TO = LocalTime.of(23, 0);

    public static final String MOST_AFFECTED = "most_affected";
    public static final String LEAST_AFFECTED = "least_affected";
    public static final String LEFT = "left";
    public static final String RIGHT = "right";

    public static final String UNITS = "g";
    public static final double RANGE_G = 8.0;
    public static final int COUNTS_PER_G = 4096;   // an int16 holds the whole 8 g range

    public static final WatchConfig DEFAULT =
            new WatchConfig(DEFAULT_RATE_HZ, DEFAULT_CHUNK_MINUTES, DEFAULT_FROM, DEFAULT_TO, MOST_AFFECTED);

    public final int rateHz;
    public final int chunkMinutes;
    public final LocalTime from;   // recording starts, local time
    public final LocalTime to;     // and stops
    public final String wrist;

    public WatchConfig(int rateHz, int chunkMinutes, LocalTime from, LocalTime to, String wrist) {
        this.rateHz = rateHz;
        this.chunkMinutes = chunkMinutes;
        this.from = from;
        this.to = to;
        this.wrist = wrist;
    }

    /** {@code settings.watch} from the care plan, or null for the defaults. */
    public static WatchConfig parse(JSONObject o) {
        if (o == null) return DEFAULT;
        int rate = Js.integer(o, "rate_hz", DEFAULT_RATE_HZ);
        int chunk = Js.integer(o, "chunk_minutes", DEFAULT_CHUNK_MINUTES);
        String wrist = Js.str(o, "wrist");
        boolean wristOk = LEFT.equals(wrist) || RIGHT.equals(wrist) || MOST_AFFECTED.equals(wrist) || LEAST_AFFECTED.equals(wrist);
        return new WatchConfig(rate >= 25 && rate <= 200 ? rate : DEFAULT_RATE_HZ,
                chunk >= 1 && chunk <= 60 ? chunk : DEFAULT_CHUNK_MINUTES,
                time(Js.str(o, "from"), DEFAULT_FROM), time(Js.str(o, "to"), DEFAULT_TO),
                wristOk ? wrist : MOST_AFFECTED);
    }

    private static LocalTime time(String s, LocalTime fallback) {
        try {
            return s == null ? fallback : LocalTime.parse(s);
        } catch (DateTimeParseException e) {
            return fallback;
        }
    }

    /** What the phone sends the watch over the Data Layer, in the same shape. */
    public JSONObject toJson() throws JSONException {
        return new JSONObject().put("rate_hz", rateHz).put("chunk_minutes", chunkMinutes)
                .put("from", Js.hhmm(from)).put("to", Js.hhmm(to)).put("wrist", wrist);
    }

    /** True inside the recording hours. A window that ends after midnight (from later than to) wraps. */
    public boolean recordsAt(LocalTime t) {
        if (from.equals(to)) return true;
        if (from.isBefore(to)) return !t.isBefore(from) && t.isBefore(to);
        return !t.isBefore(from) || t.isBefore(to);
    }

    /**
     * When recording next starts or stops after {@code now}: the next {@code from} or {@code to}, whichever comes
     * first. Null when recording never stops (from equals to).
     */
    public ZonedDateTime nextChange(ZonedDateTime now) {
        if (from.equals(to)) return null;
        ZonedDateTime a = next(now, from), b = next(now, to);
        return a.isBefore(b) ? a : b;
    }

    private static ZonedDateTime next(ZonedDateTime now, LocalTime t) {
        ZonedDateTime at = now.toLocalDate().atTime(t).atZone(now.getZone());
        return at.isAfter(now) ? at : now.toLocalDate().plusDays(1).atTime(t).atZone(now.getZone());
    }

    public long chunkMillis() { return chunkMinutes * 60_000L; }

    public int samplesPerChunk() { return rateHz * 60 * chunkMinutes; }
}
