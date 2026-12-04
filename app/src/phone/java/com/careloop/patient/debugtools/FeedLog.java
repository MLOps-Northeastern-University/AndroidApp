package com.careloop.patient.debugtools;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.LocalDate;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * The demo replay's live feed: the newest events (each chunk saved, dose logged, check-in sent, and the replay's own
 * start and stop) in a ring of {@link #MAX}, each with what became of it at the server, and today's counters. The
 * states come from the sync (SyncEngine's item listener), never made up here: an item waits until the sync says the
 * API took it, rejected it, dropped it, or will retry. Pure Java, so the unit tests cover it. Not thread-safe: Feed
 * holds the one copy.
 */
public final class FeedLog {
    public static final int MAX = 200;
    public static final long NO_SHIFT = Long.MIN_VALUE;

    public static final String CHUNK = "chunk", DOSE = "dose", CHECK_IN = "check_in", INFO = "info";

    /** States: queued, then what the sync reported. SKIPPED: never queued (no medicine matched, say). */
    public static final String WAITING = "waiting", SENT = "sent", REJECTED = "rejected", DROPPED = "dropped",
            RETRY = "retry", KEPT = "kept", SKIPPED = "skipped", NONE = "";

    public static final class Event {
        public long seq;
        public String kind = INFO;
        public long atMs;          // when it happened: saved, taken, answered
        public String clientId;    // the outbox item's, or null
        public String label = "";  // what it was: the drug, the answer, the note
        public String state = NONE;
        public String code;        // the sync's code for a failure
        public int tries;
        public long startMs, endMs;   // a chunk's span; a check-in's hour
        public int samples, bytes;
        public double minutes;     // a chunk's movement, in minutes
        /** Recording time minus wall time for this event's times (the replay's shift), or NO_SHIFT. */
        public long shiftMs = NO_SHIFT;

        Event copy() {
            Event e = new Event();
            e.seq = seq;
            e.kind = kind;
            e.atMs = atMs;
            e.clientId = clientId;
            e.label = label;
            e.state = state;
            e.code = code;
            e.tries = tries;
            e.startMs = startMs;
            e.endMs = endMs;
            e.samples = samples;
            e.bytes = bytes;
            e.minutes = minutes;
            e.shiftMs = shiftMs;
            return e;
        }
    }

    /** Today's counts. */
    public static final class Counters {
        public int chunks, chunksSent, doses, checkIns;
        public double minutesSent;
        public long lastSentMs;   // the newest item the API took, of any kind (0: none yet)
    }

    private final ArrayDeque<Event> events = new ArrayDeque<>();
    private long nextSeq = 1;
    private LocalDate day;
    private int chunks, chunksSent, doses, checkIns;
    private double minutesSent;
    private long lastSentMs;

    // ---- events ----

    public static Event chunk(long atMs, String clientId, long startMs, long endMs, int samples, int bytes, int rateHz) {
        Event e = new Event();
        e.kind = CHUNK;
        e.atMs = atMs;
        e.clientId = clientId;
        e.startMs = startMs;
        e.endMs = endMs;
        e.samples = samples;
        e.bytes = bytes;
        e.minutes = rateHz > 0 ? samples / (double) rateHz / 60.0 : 0;
        e.state = clientId == null ? SKIPPED : WAITING;
        return e;
    }

    /** A dose: queued with its client id, or skipped (null id) with why in the label. */
    public static Event dose(long takenAtMs, String clientId, String label) {
        Event e = new Event();
        e.kind = DOSE;
        e.atMs = takenAtMs;
        e.clientId = clientId;
        e.label = label;
        e.state = clientId == null ? SKIPPED : WAITING;
        return e;
    }

    public static Event checkIn(long answeredAtMs, long hourMs, String clientId, String label) {
        Event e = new Event();
        e.kind = CHECK_IN;
        e.atMs = answeredAtMs;
        e.startMs = hourMs;
        e.endMs = hourMs + 3_600_000L;
        e.clientId = clientId;
        e.label = label;
        e.state = clientId == null ? SKIPPED : WAITING;
        return e;
    }

    public static Event info(long atMs, String label) {
        Event e = new Event();
        e.atMs = atMs;
        e.label = label;
        return e;
    }

    /** Adds an event (the oldest goes past {@link #MAX}) and counts it for {@code today}. */
    public void add(Event e, LocalDate today) {
        rollTo(today);
        e.seq = nextSeq++;
        events.addLast(e);
        while (events.size() > MAX) events.removeFirst();
        if (WAITING.equals(e.state)) {
            if (CHUNK.equals(e.kind)) chunks++;
            else if (DOSE.equals(e.kind)) doses++;
            else if (CHECK_IN.equals(e.kind)) checkIns++;
        }
    }

    /**
     * What the sync said about an outbox item. Any item the API took moves "last sent", ours or not. Returns true
     * when one of the feed's events was that item. A chunk counts as sent today the first time it is sent.
     */
    public boolean outcome(String clientId, String outcome, String code, long nowMs, LocalDate today) {
        rollTo(today);
        if (SENT.equals(outcome)) lastSentMs = Math.max(lastSentMs, nowMs);
        if (clientId == null) return false;
        for (Iterator<Event> it = events.descendingIterator(); it.hasNext(); ) {
            Event e = it.next();
            if (!clientId.equals(e.clientId)) continue;
            boolean wasSent = SENT.equals(e.state);
            e.state = outcome;
            e.code = code;
            if (RETRY.equals(outcome)) e.tries++;
            if (SENT.equals(outcome) && !wasSent && CHUNK.equals(e.kind)) {
                chunksSent++;
                minutesSent += e.minutes;
            }
            return true;
        }
        return false;
    }

    /** The events, newest first (copies). */
    public List<Event> newestFirst() {
        List<Event> out = new ArrayList<>(events.size());
        for (Iterator<Event> it = events.descendingIterator(); it.hasNext(); ) out.add(it.next().copy());
        return out;
    }

    public int size() { return events.size(); }

    /** Today's counters; zeros when nothing happened today yet. */
    public Counters counters(LocalDate today) {
        Counters c = new Counters();
        c.lastSentMs = lastSentMs;
        if (!today.equals(day)) return c;
        c.chunks = chunks;
        c.chunksSent = chunksSent;
        c.minutesSent = minutesSent;
        c.doses = doses;
        c.checkIns = checkIns;
        return c;
    }

    private void rollTo(LocalDate today) {
        if (today.equals(day)) return;
        day = today;
        chunks = chunksSent = doses = checkIns = 0;
        minutesSent = 0;
    }

    // ---- how the feed shows a state ----

    public static final int TONE_NONE = 0, TONE_GOOD = 1, TONE_WAIT = 2, TONE_WARN = 3, TONE_BAD = 4;

    /**
     * The state as the feed shows it. {@code inOutbox}: the item is still in the outbox. A waiting item that has left
     * the outbox with no word from the sync says so, rather than claiming it was sent.
     */
    public static String stateText(Event e, boolean inOutbox) {
        switch (e.state) {
            case WAITING: return inOutbox ? "Waiting" : "Left the outbox";
            case SENT: return "Accepted";
            case RETRY: return "Retrying" + (e.tries > 1 ? " (" + e.tries + ")" : "");
            case KEPT: return "Kept: no watch call";
            case REJECTED: return "Rejected" + (e.code == null ? "" : ": " + e.code);
            case DROPPED: return "Dropped" + (e.code == null ? "" : ": " + e.code);
            case SKIPPED: return "Skipped";
            default: return "";
        }
    }

    public static int tone(Event e, boolean inOutbox) {
        switch (e.state) {
            case SENT: return TONE_GOOD;
            case WAITING: return inOutbox ? TONE_WAIT : TONE_NONE;
            case RETRY:
            case KEPT:
            case SKIPPED: return TONE_WARN;
            case REJECTED:
            case DROPPED: return TONE_BAD;
            default: return TONE_NONE;
        }
    }

    /** "Outbox: 2 chunks, 1 dose waiting" (chunks, doses, check-ins, then the rest), or "Outbox: empty, everything is sent". */
    public static String outboxLine(java.util.Map<String, Integer> counts) {
        StringBuilder sb = new StringBuilder();
        String[][] named = {{"watch_chunk", "chunk", "chunks"}, {"dose", "dose", "doses"}, {"response", "check-in", "check-ins"}};
        int other = 0;
        for (java.util.Map.Entry<String, Integer> e : counts.entrySet()) other += e.getValue() == null ? 0 : e.getValue();
        for (String[] n : named) {
            Integer k = counts.get(n[0]);
            if (k == null || k == 0) continue;
            other -= k;
            if (sb.length() > 0) sb.append(", ");
            sb.append(k).append(' ').append(k == 1 ? n[1] : n[2]);
        }
        if (other > 0) sb.append(sb.length() > 0 ? ", " : "").append(other).append(other == 1 ? " other item" : " other items");
        return sb.length() == 0 ? "Outbox: empty, everything is sent" : "Outbox: " + sb + " waiting";
    }

    // ---- saved as JSON (Feed keeps it in a file) ----

    public JSONObject toJson() throws JSONException {
        JSONArray a = new JSONArray();
        for (Event e : events) {
            a.put(new JSONObject().put("seq", e.seq).put("kind", e.kind).put("at", e.atMs)
                    .put("id", e.clientId == null ? JSONObject.NULL : e.clientId).put("label", e.label)
                    .put("state", e.state).put("code", e.code == null ? JSONObject.NULL : e.code).put("tries", e.tries)
                    .put("start", e.startMs).put("end", e.endMs).put("samples", e.samples).put("bytes", e.bytes)
                    .put("minutes", e.minutes).put("shift", e.shiftMs));
        }
        return new JSONObject().put("events", a).put("next", nextSeq)
                .put("day", day == null ? JSONObject.NULL : day.toString())
                .put("chunks", chunks).put("chunks_sent", chunksSent).put("minutes_sent", minutesSent)
                .put("doses", doses).put("check_ins", checkIns).put("last_sent", lastSentMs);
    }

    public static FeedLog fromJson(JSONObject o) {
        FeedLog f = new FeedLog();
        if (o == null) return f;
        JSONArray a = o.optJSONArray("events");
        for (int i = 0; a != null && i < a.length(); i++) {
            JSONObject j = a.optJSONObject(i);
            if (j == null) continue;
            Event e = new Event();
            e.seq = j.optLong("seq");
            e.kind = j.optString("kind", INFO);
            e.atMs = j.optLong("at");
            e.clientId = j.isNull("id") ? null : j.optString("id");
            e.label = j.optString("label");
            e.state = j.optString("state", NONE);
            e.code = j.isNull("code") ? null : j.optString("code");
            e.tries = j.optInt("tries");
            e.startMs = j.optLong("start");
            e.endMs = j.optLong("end");
            e.samples = j.optInt("samples");
            e.bytes = j.optInt("bytes");
            e.minutes = j.optDouble("minutes", 0);
            e.shiftMs = j.optLong("shift", NO_SHIFT);
            f.events.addLast(e);
        }
        while (f.events.size() > MAX) f.events.removeFirst();
        f.nextSeq = Math.max(o.optLong("next", 1), f.events.isEmpty() ? 1 : f.events.peekLast().seq + 1);
        String d = o.isNull("day") ? null : o.optString("day", null);
        f.day = d == null || d.isEmpty() ? null : LocalDate.parse(d);
        f.chunks = o.optInt("chunks");
        f.chunksSent = o.optInt("chunks_sent");
        f.minutesSent = o.optDouble("minutes_sent", 0);
        f.doses = o.optInt("doses");
        f.checkIns = o.optInt("check_ins");
        f.lastSentMs = o.optLong("last_sent");
        return f;
    }
}
