package com.careloop.patient.debugtools;

import com.careloop.patient.core.pack.QuickCheckIn;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.zip.GZIPInputStream;

/**
 * The demo patients' replay files (tools/make_demo_replays.py writes them) and the arithmetic of replaying them live.
 * Pure Java, so the unit tests cover it.
 *
 * manifest.json lists the demo patients: their summary, side, prescription, doses (day, second of the day, drug, mg),
 * check-ins (the diary's hourly answers) and one file per day. A day file is gzip of: "CRP1", then little-endian int32
 * rate (Hz, 50 for COPS), counts per g, the number of segments, and per segment int32 start (ms after that day's
 * midnight) and sample count, then int16 x, y, z per sample. A segment is continuous wrist movement at the rate; a gap
 * between segments is the watch not worn.
 *
 * The recording plays on the phone's clock with each time of day kept: the day worn at the time of day Start is
 * pressed plays that date, the next day the next date, and the lowest again after the last (see {@link Clock}).
 */
public final class ReplayFormat {
    public static final String MAGIC = "CRP1";
    public static final String GROUP_DEMO = "demo";

    private ReplayFormat() {}

    /** One demo patient, as the manifest lists them. */
    public static final class Patient {
        public final String id, summary, side;
        /** "demo": the phone replays it; "test": the server's simulator does. Missing means demo. */
        public final String group;
        public final boolean dbs;
        public final List<DayFile> days;
        public final List<ReplayDose> doses;
        public final List<Medicine> medicines;
        public final List<CheckIn> checkIns;

        Patient(String id, String summary, String side, String group, boolean dbs, List<DayFile> days,
                List<ReplayDose> doses, List<Medicine> medicines, List<CheckIn> checkIns) {
            this.id = id;
            this.summary = summary;
            this.side = side;
            this.group = group;
            this.dbs = dbs;
            this.days = days;
            this.doses = doses;
            this.medicines = medicines;
            this.checkIns = checkIns;
        }

        /** One of the phone's presets (the "demo" group). */
        public boolean isDemo() { return GROUP_DEMO.equals(group); }

        public DayFile day(int index) {
            for (DayFile d : days) if (d.day == index) return d;
            return null;
        }

        /** The manifest's first day (COPS diaries may count from 1): it plays on the date the replay starts. */
        public int firstDay() {
            int first = Integer.MAX_VALUE;
            for (DayFile d : days) first = Math.min(first, d.day);
            return first == Integer.MAX_VALUE ? 0 : first;
        }

        public int lastDay() {
            int last = -1;
            for (DayFile d : days) last = Math.max(last, d.day);
            return last;
        }

        /** Calendar days from the first to the last day file, both counted (a day with no file in between counts). */
        public int dayCount() {
            return days.isEmpty() ? 0 : lastDay() - firstDay() + 1;
        }

        public long totalBytes() {
            long sum = 0;
            for (DayFile d : days) sum += d.bytes;
            return sum;
        }
    }

    public static final class DayFile {
        public final int day;
        public final String file, sha256;
        public final long bytes;
        public final int wornMinutes;   // -1 when the manifest does not say

        DayFile(int day, String file, long bytes, String sha256, int wornMinutes) {
            this.day = day;
            this.file = file;
            this.bytes = bytes;
            this.sha256 = sha256;
            this.wornMinutes = wornMinutes;
        }
    }

    /** A dose the COPS diary records: day, seconds after that day's midnight, the drug and its mg. */
    public static final class ReplayDose implements Comparable<ReplayDose> {
        public final int day, secondOfDay;
        public final String drug;
        public final double mg;

        public ReplayDose(int day, int secondOfDay, String drug, double mg) {
            this.day = day;
            this.secondOfDay = secondOfDay;
            this.drug = drug;
            this.mg = mg;
        }

        @Override public int compareTo(ReplayDose o) {
            return day != o.day ? Integer.compare(day, o.day) : Integer.compare(secondOfDay, o.secondOfDay);
        }
    }

    /**
     * One diary hour's answers. {@code day} and {@code secondOfDay} say when it was answered (just after the hour, so an
     * 11 pm hour is answered on the next day); {@code hourSecond} is the start of the hour it describes, after the
     * midnight of the day that hour is on. Null scores were not answered.
     */
    public static final class CheckIn implements Comparable<CheckIn> {
        public final int day, secondOfDay, hourSecond;
        public final Integer kinesia;   // -3 to 3, null when asleep or not answered
        public final boolean asleep;
        public final Integer tremor;    // 0 to 2
        public final Boolean freezing, fall;

        public CheckIn(int day, int secondOfDay, int hourSecond, Integer kinesia, boolean asleep, Integer tremor,
                       Boolean freezing, Boolean fall) {
            this.day = day;
            this.secondOfDay = secondOfDay;
            this.hourSecond = hourSecond;
            this.kinesia = kinesia;
            this.asleep = asleep;
            this.tremor = tremor;
            this.freezing = freezing;
            this.fall = fall;
        }

        /** The day the described hour is on: the day before when the hour starts later in the day than the answer. */
        public int hourDay() { return hourSecond > secondOfDay ? day - 1 : day; }

        @Override public int compareTo(CheckIn o) {
            return day != o.day ? Integer.compare(day, o.day) : Integer.compare(secondOfDay, o.secondOfDay);
        }
    }

    /** A medicine for the prescription the clinic sets: the COPS drug, its usual mg and times. */
    public static final class Medicine {
        public final String name, dose;
        public final List<String> times;

        Medicine(String name, String dose, List<String> times) {
            this.name = name;
            this.dose = dose;
            this.times = times;
        }
    }

    public static List<Patient> parseManifest(JSONObject o) throws JSONException {
        if (!MAGIC.equals(o.optString("format"))) throw new JSONException("not a " + MAGIC + " manifest");
        List<Patient> out = new ArrayList<>();
        JSONArray ps = o.getJSONArray("patients");
        for (int i = 0; i < ps.length(); i++) {
            JSONObject p = ps.getJSONObject(i);
            List<DayFile> days = new ArrayList<>();
            JSONArray ds = p.getJSONArray("days");
            for (int j = 0; j < ds.length(); j++) {
                JSONObject d = ds.getJSONObject(j);
                days.add(new DayFile(d.getInt("day"), d.getString("file"), d.getLong("bytes"), d.getString("sha256"),
                        d.optInt("worn_minutes", -1)));
            }
            List<ReplayDose> doses = new ArrayList<>();
            JSONArray dd = p.optJSONArray("doses");
            for (int j = 0; dd != null && j < dd.length(); j++) {
                JSONObject d = dd.getJSONObject(j);
                doses.add(new ReplayDose(d.getInt("day"), d.getInt("second"), d.getString("drug"), d.optDouble("mg", 0)));
            }
            Collections.sort(doses);
            List<Medicine> meds = new ArrayList<>();
            JSONArray ms = p.optJSONArray("medicines");
            for (int j = 0; ms != null && j < ms.length(); j++) {
                JSONObject m = ms.getJSONObject(j);
                List<String> times = new ArrayList<>();
                JSONArray ts = m.optJSONArray("times");
                for (int k = 0; ts != null && k < ts.length(); k++) times.add(ts.getString(k));
                meds.add(new Medicine(m.getString("name"), m.optString("dose"), times));
            }
            List<CheckIn> checkIns = new ArrayList<>();
            JSONArray cs = p.optJSONArray("check_ins");   // older manifests have none
            for (int j = 0; cs != null && j < cs.length(); j++) {
                JSONObject c = cs.getJSONObject(j);
                checkIns.add(new CheckIn(c.getInt("day"), c.getInt("second"), c.getInt("hour_second"),
                        optInt(c, "kinesia_score"), c.optBoolean("asleep", false), optInt(c, "tremor_score"),
                        optBool(c, "freezing"), optBool(c, "fall")));
            }
            Collections.sort(checkIns);
            String group = p.optString("group", GROUP_DEMO);
            out.add(new Patient(p.getString("id"), p.optString("summary"), p.optString("side", "right"),
                    group.isEmpty() ? GROUP_DEMO : group, p.optBoolean("dbs", false), days, doses, meds, checkIns));
        }
        return out;
    }

    /** The patients the phone offers as presets: the "demo" group, in the manifest's order. */
    public static List<Patient> demoPatients(List<Patient> all) {
        List<Patient> out = new ArrayList<>();
        if (all != null) for (Patient p : all) if (p.isDemo()) out.add(p);
        return out;
    }

    private static Integer optInt(JSONObject o, String key) {
        return o.isNull(key) ? null : o.optInt(key);
    }

    private static Boolean optBool(JSONObject o, String key) {
        return o.isNull(key) ? null : o.optBoolean(key);
    }

    /** One continuous stretch of a day file: start (ms after midnight), rate, counts per g, and the samples. */
    public static final class Segment {
        public final long startMs;
        public final int rateHz, countsPerG;
        public final short[] xyz;   // x, y, z per sample

        public Segment(long startMs, int rateHz, int countsPerG, short[] xyz) {
            this.startMs = startMs;
            this.rateHz = rateHz;
            this.countsPerG = countsPerG;
            this.xyz = xyz;
        }

        public int samples() { return xyz.length / 3; }

        /** Milliseconds after midnight of sample i. */
        public double timeMs(int i) { return startMs + i * 1000.0 / rateHz; }

        public long endMs() { return startMs + Math.round(samples() * 1000.0 / rateHz); }
    }

    /** Reads a whole day file (gzip, CRP1), streaming, so only the samples are held. */
    public static List<Segment> readDay(InputStream gz) throws IOException {
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(gz, 1 << 16), 1 << 16))) {
            byte[] magic = new byte[4];
            in.readFully(magic);
            if (!MAGIC.equals(new String(magic, StandardCharsets.US_ASCII))) throw new IOException("not a " + MAGIC + " file");
            int rate = le(in), countsPerG = le(in), n = le(in);
            if (rate <= 0 || rate > 1000 || countsPerG <= 0 || n < 0 || n > 1_000_000) throw new IOException("bad " + MAGIC + " header");
            List<Segment> out = new ArrayList<>(n);
            byte[] buf = new byte[6 * 4096];
            for (int s = 0; s < n; s++) {
                long start = le(in) & 0xffffffffL;
                int samples = le(in);
                if (samples < 0 || samples > rate * 86_400) throw new IOException("bad " + MAGIC + " segment");
                short[] xyz = new short[samples * 3];
                for (int done = 0; done < xyz.length; ) {
                    int k = Math.min(buf.length / 2, xyz.length - done);
                    in.readFully(buf, 0, k * 2);
                    for (int j = 0; j < k; j++) xyz[done + j] = (short) ((buf[2 * j] & 0xff) | (buf[2 * j + 1] << 8));
                    done += k;
                }
                out.add(new Segment(start, rate, countsPerG, xyz));
            }
            return out;
        } catch (EOFException e) {
            throw new IOException("truncated " + MAGIC + " file", e);
        }
    }

    private static int le(DataInputStream in) throws IOException {
        return Integer.reverseBytes(in.readInt());
    }

    // ---- the replay clock -------------------------------------------------------------------------------------

    /**
     * Maps the recording onto the phone's calendar with each time of day kept, as the server's simulator (tools/sim)
     * does: the start day ({@link #chooseStartDay}) plays on {@code firstDate} (the local date Start was pressed), the
     * next manifest day on the next date, and after the last day the lowest day again, for as long as it runs. A dose
     * at 06:30 plays at 06:30 and a check-in about 14:00 is about 14:00. A day just outside the manifest's (a check-in
     * answered after the last day's midnight, an hour before the lowest day) is the day it touches in that order. Times
     * are counted from each local midnight, so on a daylight saving day the hours after the change move by an hour.
     * Recording time ({@link #recAt}) is ms after the lowest day's midnight, for the displays.
     */
    public static final class Clock {
        public static final long DAY_MS = 86_400_000L;
        public final LocalDate firstDate;
        public final int startDay, lowestDay, lastDay;
        public final ZoneId zone;
        public final boolean loops;
        private final int n;   // days in one play, the gaps included

        /** The live replay: {@code startDay} today, then on, wrapping to the lowest day after the last. */
        public Clock(LocalDate firstDate, int startDay, int lowestDay, int lastDay, ZoneId zone) {
            this(firstDate, startDay, lowestDay, Math.max(lastDay, lowestDay), zone, true);
        }

        /** Plays once: {@code firstDay} on {@code firstDate} and each later day on its own later date. */
        public Clock(LocalDate firstDate, int firstDay, ZoneId zone) {
            this(firstDate, firstDay, firstDay, firstDay + 36_500, zone, false);
        }

        private Clock(LocalDate firstDate, int startDay, int lowestDay, int lastDay, ZoneId zone, boolean loops) {
            this.firstDate = firstDate;
            this.startDay = startDay;
            this.lowestDay = lowestDay;
            this.lastDay = lastDay;
            this.zone = zone;
            this.loops = loops;
            this.n = lastDay - lowestDay + 1;
        }

        /** Dates after {@code firstDate} of an instant (0 on the start date; negative before it). */
        public int positionAt(long epochMs) {
            return (int) ChronoUnit.DAYS.between(firstDate, Instant.ofEpochMilli(epochMs).atZone(zone).toLocalDate());
        }

        /** The manifest day that plays on a date, or Integer.MIN_VALUE before the start (or after a single play). */
        public int dayAtPosition(int p) {
            if (p < 0) return Integer.MIN_VALUE;
            if (!loops) return startDay + p <= lastDay ? startDay + p : Integer.MIN_VALUE;
            return lowestDay + Math.floorMod(startDay - lowestDay + p, n);
        }

        /** The manifest day playing at an instant, or Integer.MIN_VALUE. */
        public int dayAt(long epochMs) { return dayAtPosition(positionAt(epochMs)); }

        /** Which play of the recording an instant is in: 0, then 1 after the first wrap, and so on. */
        public long cycleAt(long epochMs) {
            return loops ? Math.floorDiv(startDay - lowestDay + positionAt(epochMs), n) : 0;
        }

        /** The recording time playing at an instant: its manifest day (after the lowest) and its time of day. */
        public long recAt(long epochMs) {
            int p = positionAt(epochMs);
            int day = dayAtPosition(p);
            if (day == Integer.MIN_VALUE) day = startDay + p;
            return (day - lowestDay) * DAY_MS + (epochMs - dateStartMs(p));
        }

        long dateStartMs(int p) {
            return firstDate.plusDays(p).atStartOfDay(zone).toInstant().toEpochMilli();
        }

        /** The day as it plays in the cycle: a day past the last is the lowest again, and so on. */
        private int inCycle(int day) {
            return loops ? lowestDay + Math.floorMod(day - lowestDay, n) : day;
        }

        /** Epoch ms of a manifest day's midnight, the first time it plays (on or after the start date). */
        public long dayStartMs(int day) {
            return dateStartMs(loops ? Math.floorMod(inCycle(day) - startDay, n) : day - startDay);
        }

        public long doseMs(ReplayDose d) { return dayStartMs(d.day) + d.secondOfDay * 1000L; }

        /** When the check-in is answered, the first time. */
        public long checkInMs(CheckIn c) { return dayStartMs(c.day) + c.secondOfDay * 1000L; }

        /** The start of the hour the check-in describes, for its first answer: a fixed time before it. */
        public long hourMs(CheckIn c) { return checkInMs(c) - hourBefore(c); }

        /** Every wall time a manifest day's time of day plays at in (fromMs, toMs]. */
        List<Long> occurrences(int day, long msOfDay, long fromMs, long toMs) {
            List<Long> out = new ArrayList<>();
            int want = inCycle(day);
            for (int p = Math.max(0, positionAt(fromMs) - 1), last = positionAt(toMs) + 1; p <= last; p++) {
                if (dayAtPosition(p) != want) continue;
                long t = dateStartMs(p) + msOfDay;
                if (t > fromMs && t <= toMs) out.add(t);
            }
            return out;
        }

        /** When a single play is over (after its last day, or a later dose or check-in). Never when it loops. */
        public long endMs(Patient p) {
            if (loops) return Long.MAX_VALUE;
            long end = dayStartMs(p.lastDay() + 1);
            for (ReplayDose d : p.doses) end = Math.max(end, doseMs(d) + 1000);
            for (CheckIn c : p.checkIns) end = Math.max(end, checkInMs(c) + 1000);
            return end;
        }
    }

    /** How long before its answer a check-in's hour starts (65 minutes for the diary's hours). */
    static long hourBefore(CheckIn c) {
        return (c.day - c.hourDay()) * Clock.DAY_MS + (c.secondOfDay - c.hourSecond) * 1000L;
    }

    /** The time of day of a recording time. */
    public static java.time.LocalTime recordingTime(long rec) {
        return java.time.LocalTime.ofNanoOfDay(Math.floorMod(rec, Clock.DAY_MS) * 1_000_000L);
    }

    /** "recording day 1, 16:42": a recording time as the replay shows it. */
    public static String recordingLabel(long rec, String timeOfDay) {
        return "recording day " + (Math.floorDiv(rec, Clock.DAY_MS) + 1) + ", " + timeOfDay;
    }

    /** When the watch was on in a day file: [start, end) ms after midnight per segment, with no samples kept. */
    public static List<long[]> readSpans(InputStream gz) throws IOException {
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(gz, 1 << 16), 1 << 16))) {
            byte[] magic = new byte[4];
            in.readFully(magic);
            if (!MAGIC.equals(new String(magic, StandardCharsets.US_ASCII))) throw new IOException("not a " + MAGIC + " file");
            int rate = le(in), countsPerG = le(in), n = le(in);
            if (rate <= 0 || rate > 1000 || countsPerG <= 0 || n < 0 || n > 1_000_000) throw new IOException("bad " + MAGIC + " header");
            List<long[]> out = new ArrayList<>(n);
            byte[] skip = new byte[1 << 16];
            for (int s = 0; s < n; s++) {
                long start = le(in) & 0xffffffffL;
                int samples = le(in);
                if (samples < 0 || samples > rate * 86_400) throw new IOException("bad " + MAGIC + " segment");
                for (long left = samples * 6L; left > 0; ) {
                    int k = (int) Math.min(skip.length, left);
                    in.readFully(skip, 0, k);
                    left -= k;
                }
                out.add(new long[]{start, start + Math.round(samples * 1000.0 / rate)});
            }
            return out;
        } catch (EOFException e) {
            throw new IOException("truncated " + MAGIC + " file", e);
        }
    }

    /** A day's spans ({@link #readSpans}), or null when there is no file for that day. */
    public interface SpanLoader { List<long[]> spans(int day) throws IOException; }

    /** "Has movement now or soon": a span on at the time of day, or starting within this long after it. */
    public static final long START_WITHIN_MS = 15 * 60_000L;

    /**
     * Which manifest day plays today when the replay starts at {@code msOfDay} (ms after local midnight): the first
     * day whose file has movement then or within {@link #START_WITHIN_MS}, so the watch records from the moment Start
     * is pressed. When none has (at night nobody wore it), the first full day: the day with the most worn minutes
     * after the lowest (the lowest is often only an evening), and the replay waits until its data starts.
     */
    public static int chooseStartDay(Patient p, SpanLoader spans, long msOfDay) throws IOException {
        List<Integer> withFiles = new ArrayList<>();
        for (int d = p.firstDay(); d <= p.lastDay(); d++) if (p.day(d) != null) withFiles.add(d);
        java.util.Map<Integer, Long> worn = new java.util.HashMap<>();
        for (int d : withFiles) {
            List<long[]> on = spans.spans(d);
            long total = 0;
            if (on != null) {
                for (long[] s : on) {
                    if (s[0] <= msOfDay + START_WITHIN_MS && s[1] > msOfDay) return d;
                    total += s[1] - s[0];
                }
            }
            int fromManifest = p.day(d).wornMinutes;
            worn.put(d, fromManifest >= 0 ? fromManifest * 60_000L : total);
        }
        int best = p.firstDay();
        long bestWorn = -1;
        for (int d : withFiles) {
            if (d == p.firstDay() && withFiles.size() > 1) continue;
            long w = worn.get(d);
            if (w > bestWorn) {
                best = d;
                bestWorn = w;
            }
        }
        return best;
    }

    /** When the replayed watch next has movement after {@code nowMs} (looking a whole play ahead), or -1. */
    public static long nextDataMs(Clock clock, SpanLoader spans, long nowMs) throws IOException {
        int p0 = Math.max(0, clock.positionAt(nowMs));
        for (int p = p0; p <= p0 + clock.n; p++) {
            int day = clock.dayAtPosition(p);
            if (day == Integer.MIN_VALUE) continue;
            List<long[]> on = spans.spans(day);
            if (on == null) continue;
            long base = clock.dateStartMs(p);
            long best = -1;
            for (long[] s : on) {
                long a = base + s[0], b = base + s[1];
                if (a <= nowMs && b > nowMs) return nowMs;   // on now
                if (a > nowMs && (best < 0 || a < best)) best = a;
            }
            if (best > 0) return best;
        }
        return -1;
    }

    /** A sample at its wall-clock time (epoch ms), in counts. */
    public interface SampleSink { void sample(double tMs, short x, short y, short z, int countsPerG); }

    /** A day's segments, or null when the patient has no file for that day. */
    public interface DayLoader { List<Segment> load(int day) throws IOException; }

    /**
     * Feeds, in time order, every sample whose wall time is in (fromMs, toMs], at that time. Days are loaded one at a
     * time, in order, so an interval across midnight reads the next date's day after the first (the lowest day again
     * after the last). A gap between segments gives no samples. Returns how many samples were fed.
     */
    public static int samplesBetween(Clock clock, long fromMs, long toMs, DayLoader loader, SampleSink sink) throws IOException {
        if (toMs <= fromMs) return 0;
        int fed = 0;
        for (int p = clock.positionAt(fromMs), last = clock.positionAt(toMs); p <= last; p++) {
            int day = clock.dayAtPosition(p);
            if (day == Integer.MIN_VALUE) continue;   // before the start date
            List<Segment> segs = loader.load(day);
            if (segs == null) continue;
            long base = clock.dateStartMs(p);
            for (Segment s : segs) {
                long relFrom = fromMs - base - s.startMs, relTo = toMs - base - s.startMs;
                if (relTo < 0) continue;
                // The first sample after relFrom and the last at or before relTo, i * 1000 / rate after the start
                int lo = relFrom < 0 ? 0 : (int) Math.min(Integer.MAX_VALUE, relFrom * s.rateHz / 1000 + 1);
                int hi = (int) Math.min(s.samples() - 1L, relTo * s.rateHz / 1000);
                for (int i = lo; i <= hi; i++) {
                    sink.sample(base + s.timeMs(i), s.xyz[3 * i], s.xyz[3 * i + 1], s.xyz[3 * i + 2], s.countsPerG);
                    fed++;
                }
            }
        }
        return fed;
    }

    /** A dose or check-in that comes due, at its wall time ({@code hourMs}: a check-in's hour). */
    public static final class Due<T> {
        public final T item;
        public final long atMs, hourMs;

        Due(T item, long atMs, long hourMs) {
            this.item = item;
            this.atMs = atMs;
            this.hourMs = hourMs;
        }
    }

    /** The doses that play in (fromMs, toMs], in time order. */
    public static List<Due<ReplayDose>> dosesDue(Clock clock, List<ReplayDose> doses, long fromMs, long toMs) {
        List<Due<ReplayDose>> out = new ArrayList<>();
        for (ReplayDose d : doses) {
            for (long t : clock.occurrences(d.day, d.secondOfDay * 1000L, fromMs, toMs)) out.add(new Due<>(d, t, t));
        }
        out.sort((a, b) -> Long.compare(a.atMs, b.atMs));
        return out;
    }

    /** The check-ins answered in (fromMs, toMs], in time order, each with the wall time of its hour. */
    public static List<Due<CheckIn>> checkInsDue(Clock clock, List<CheckIn> checkIns, long fromMs, long toMs) {
        List<Due<CheckIn>> out = new ArrayList<>();
        for (CheckIn c : checkIns) {
            long back = hourBefore(c);
            for (long t : clock.occurrences(c.day, c.secondOfDay * 1000L, fromMs, toMs)) out.add(new Due<>(c, t, t - back));
        }
        out.sort((a, b) -> Long.compare(a.atMs, b.atMs));
        return out;
    }

    /** The next dose to play after an instant (looking a whole play ahead), or null. */
    public static Due<ReplayDose> nextDose(Clock clock, List<ReplayDose> doses, long afterMs) {
        long horizon = clock.loops ? (clock.n + 1) * Clock.DAY_MS : 3650L * Clock.DAY_MS;
        List<Due<ReplayDose>> due = dosesDue(clock, doses, afterMs, afterMs + horizon);
        return due.isEmpty() ? null : due.get(0);
    }

    /** A check-in's hour as a whole clock hour (it is one already when the zone's offset is whole hours). */
    public static long nearestHour(long hourWallMs) {
        return Math.floorDiv(hourWallMs + 1_800_000L, 3_600_000L) * 3_600_000L;
    }

    /**
     * The diary's answers in the quick check-in's terms; {@link QuickCheckIn#answers} turns them into the pack's options
     * (asleep into its Asleep option) and leaves out freezing and fall when the pack does not ask them.
     */
    public static QuickCheckIn.Reply reply(CheckIn c) {
        QuickCheckIn.Reply r = new QuickCheckIn.Reply();
        r.asleep = c.asleep;
        r.movement = c.asleep || c.kinesia == null ? null : Math.max(-QuickCheckIn.SEVERE, Math.min(QuickCheckIn.SEVERE, c.kinesia));
        r.tremor = c.tremor == null ? null : Math.max(QuickCheckIn.TREMOR_NONE, Math.min(QuickCheckIn.TREMOR_SEVERE, c.tremor));
        r.froze = c.freezing;
        r.fell = c.fall;
        return r;
    }

    /**
     * Which medicine of the prescription a COPS drug is: the one whose name shares the most words with it (L-Dopa,
     * Benserazide, Carbidopa, Ropinirole, ...), ignoring case and punctuation. -1 when none shares a word.
     */
    public static int matchMedicine(String drug, List<String> medicineNames) {
        java.util.Set<String> want = words(drug);
        int best = -1, bestScore = 0;
        for (int i = 0; i < medicineNames.size(); i++) {
            java.util.Set<String> have = words(medicineNames.get(i));
            int score = 0;
            for (String w : want) if (have.contains(w)) score++;
            if (score > bestScore) {
                best = i;
                bestScore = score;
            }
        }
        return best;
    }

    private static java.util.Set<String> words(String s) {
        java.util.Set<String> out = new java.util.HashSet<>();
        for (String w : s.toLowerCase(java.util.Locale.ROOT).replace("l-dopa", "levodopa").split("[^a-z]+")) {
            if (w.length() < 3 || w.equals("mg")) continue;
            out.add(w.startsWith("bens") ? "benserazide" : w.startsWith("carb") ? "carbidopa" : w);
        }
        return out;
    }
}
