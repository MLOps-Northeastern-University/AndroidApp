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
 * The manifest's first day plays on the date the replay starts, the next day on the next date, and so on, each at its
 * own times of day (see {@link Clock}).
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
     * Maps recording time to the phone's clock. Recording time is ms after the midnight of the patient's lowest day
     * (its day d at ms m is (d - lowest) days + m). It plays at real speed from an origin: recording time
     * {@code originRecMs} plays at {@code originWallMs}. The live replay ({@link #live}) puts the recording's first
     * sample at the moment Start was pressed and, at the end of the recording, plays it again from that first sample
     * ({@code cycleMs} later), for as long as it runs. The other constructor keeps each time of day on the phone's
     * dates, with no loop.
     */
    public static final class Clock {
        public static final long DAY_MS = 86_400_000L;
        public final int lowestDay;
        public final long originWallMs, originRecMs;
        public final long cycleMs;   // the length of one play of the recording; 0: plays once
        public final ZoneId zone;

        public Clock(int lowestDay, long originWallMs, long originRecMs, long cycleMs, ZoneId zone) {
            this.lowestDay = lowestDay;
            this.originWallMs = originWallMs;
            this.originRecMs = originRecMs;
            this.cycleMs = Math.max(0, cycleMs);
            this.zone = zone;
        }

        /** Time of day on dates: {@code firstDay} plays on {@code firstDate}, each later day on its own date, once. */
        public Clock(LocalDate firstDate, int firstDay, ZoneId zone) {
            this(firstDay, firstDate.atStartOfDay(zone).toInstant().toEpochMilli(), 0, 0, zone);
        }

        /** The live replay: the first sample ({@code firstSampleRecMs}) plays at {@code startWallMs}, then on, looping. */
        public static Clock live(Patient p, long startWallMs, long firstSampleRecMs, ZoneId zone) {
            long cycle = recordingEndMs(p) - firstSampleRecMs;
            return new Clock(p.firstDay(), startWallMs, firstSampleRecMs, Math.max(DAY_MS / 24, cycle), zone);
        }

        /** Recording time of a manifest day and ms after its midnight. */
        public long rec(int day, long msOfDay) { return (day - lowestDay) * DAY_MS + msOfDay; }

        /** The wall time a recording time plays at, in play {@code cycle} (0 the first). */
        public long wall(long rec, long cycle) { return originWallMs + (rec - originRecMs) + cycle * cycleMs; }

        /** Which play of the recording an instant is in (0 before the first loop). */
        public long cycleAt(long wallMs) {
            return cycleMs == 0 ? 0 : Math.floorDiv(wallMs - originWallMs, cycleMs);
        }

        /** The recording time playing at an instant. */
        public long recAt(long wallMs) {
            return wallMs - (originWallMs + cycleAt(wallMs) * cycleMs) + originRecMs;
        }

        /** The manifest day playing at an instant (may be before the first or past the last). */
        public int dayAt(long wallMs) { return lowestDay + (int) Math.floorDiv(recAt(wallMs), DAY_MS); }

        /** True when a recording time is played: each loop plays from the first sample to the end of the recording. */
        public boolean plays(long rec) {
            return cycleMs == 0 || (rec >= originRecMs && rec < originRecMs + cycleMs);
        }

        /** Epoch ms of a manifest day's midnight, in the first play. */
        public long dayStartMs(int day) { return wall(rec(day, 0), 0); }

        public long doseMs(ReplayDose d) { return wall(doseRec(d), 0); }

        /** When the check-in is answered, in the first play. */
        public long checkInMs(CheckIn c) { return wall(answerRec(c), 0); }

        /** The start of the hour the check-in describes, in the first play. */
        public long hourMs(CheckIn c) { return wall(hourRec(c), 0); }

        long doseRec(ReplayDose d) { return rec(d.day, d.secondOfDay * 1000L); }

        long answerRec(CheckIn c) { return rec(c.day, c.secondOfDay * 1000L); }

        long hourRec(CheckIn c) { return rec(c.hourDay(), c.hourSecond * 1000L); }

        /** Every wall time a recording time plays at in (fromMs, toMs]. */
        List<Long> occurrences(long rec, long fromMs, long toMs) {
            List<Long> out = new ArrayList<>();
            if (!plays(rec)) return out;
            long first = wall(rec, 0);
            if (cycleMs == 0) {
                if (first > fromMs && first <= toMs) out.add(first);
                return out;
            }
            for (long k = Math.max(0, Math.floorDiv(fromMs - first, cycleMs) + 1); ; k++) {
                long t = first + k * cycleMs;
                if (t > toMs) break;
                if (t > fromMs) out.add(t);
            }
            return out;
        }

        /** When a replay that plays once is over: after its last day, or its last dose or check-in. Never when it loops. */
        public long endMs(Patient p) {
            return cycleMs > 0 ? Long.MAX_VALUE : wall(recordingEndMs(p) - (p.firstDay() - lowestDay) * DAY_MS, 0);
        }
    }

    /** The end of the recording, in recording time: the end of its last day, or after a later dose or check-in. */
    public static long recordingEndMs(Patient p) {
        Clock c = new Clock(p.firstDay(), 0, 0, 0, ZoneId.of("UTC"));
        long end = (p.lastDay() - p.firstDay() + 1) * Clock.DAY_MS;
        for (ReplayDose d : p.doses) end = Math.max(end, c.doseRec(d) + 1000);
        for (CheckIn ci : p.checkIns) end = Math.max(end, c.answerRec(ci) + 1000);
        return end;
    }

    /** "recording day 1, 16:42": a recording time as the replay shows it (the clock of the recording, not the phone's). */
    public static String recordingLabel(long rec, String timeOfDay) {
        return "recording day " + (Math.floorDiv(rec, Clock.DAY_MS) + 1) + ", " + timeOfDay;
    }

    /** The time of day of a recording time. */
    public static java.time.LocalTime recordingTime(long rec) {
        return java.time.LocalTime.ofNanoOfDay(Math.floorMod(rec, Clock.DAY_MS) * 1_000_000L);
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

    /**
     * The recording time of the recording's first sample: the first segment of the lowest day (or, when that day has
     * none, of the first day that has one). -1 when no day has movement.
     */
    public static long firstSampleRec(Patient p, SpanLoader spans) throws IOException {
        for (int d = p.firstDay(); d <= p.lastDay(); d++) {
            if (p.day(d) == null) continue;
            List<long[]> on = spans.spans(d);
            if (on == null || on.isEmpty()) continue;
            long first = Long.MAX_VALUE;
            for (long[] s : on) first = Math.min(first, s[0]);
            return (d - p.firstDay()) * Clock.DAY_MS + first;
        }
        return -1;
    }

    /** A sample at its wall-clock time (epoch ms), in counts. */
    public interface SampleSink { void sample(double tMs, short x, short y, short z, int countsPerG); }

    /** A day's segments, or null when the patient has no file for that day. */
    public interface DayLoader { List<Segment> load(int day) throws IOException; }

    /**
     * Feeds, in time order, every sample whose wall time is in (fromMs, toMs], at that wall time (so the server sees
     * them as recorded now). Days are loaded one at a time, in order, so an interval across midnight reads the next
     * day's file after the first, and an interval across the end of a loop reads the end and then the first day again.
     * A gap between segments gives no samples. Returns how many samples were fed.
     */
    public static int samplesBetween(Clock clock, long fromMs, long toMs, DayLoader loader, SampleSink sink) throws IOException {
        if (toMs <= fromMs) return 0;
        int fed = 0;
        for (long k = clock.cycleAt(fromMs), lastK = clock.cycleAt(toMs); k <= lastK; k++) {
            if (k < 0) continue;
            long zero = clock.wall(0, k);   // wall time of recording time 0 in this play
            long recFrom = fromMs - zero, recTo = toMs - zero;
            if (clock.cycleMs > 0) {
                recFrom = Math.max(recFrom, clock.originRecMs - 1);
                recTo = Math.min(recTo, clock.originRecMs + clock.cycleMs - 1);
            }
            if (recTo <= recFrom) continue;
            for (long q = Math.floorDiv(recFrom, Clock.DAY_MS), lastQ = Math.floorDiv(recTo, Clock.DAY_MS); q <= lastQ; q++) {
                List<Segment> segs = loader.load(clock.lowestDay + (int) q);
                if (segs == null) continue;
                long base = zero + q * Clock.DAY_MS;   // wall time of this day's midnight
                for (Segment s : segs) {
                    long relFrom = recFrom + zero - base - s.startMs, relTo = recTo + zero - base - s.startMs;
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
        }
        return fed;
    }

    /** A dose or check-in that comes due, at its wall time ({@code hourMs}: a check-in's hour, at the same shift). */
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
        for (ReplayDose d : doses) for (long t : clock.occurrences(clock.doseRec(d), fromMs, toMs)) out.add(new Due<>(d, t, t));
        out.sort((a, b) -> Long.compare(a.atMs, b.atMs));
        return out;
    }

    /** The check-ins answered in (fromMs, toMs], in time order, each with the wall time of its hour. */
    public static List<Due<CheckIn>> checkInsDue(Clock clock, List<CheckIn> checkIns, long fromMs, long toMs) {
        List<Due<CheckIn>> out = new ArrayList<>();
        for (CheckIn c : checkIns) {
            long back = clock.answerRec(c) - clock.hourRec(c);
            for (long t : clock.occurrences(clock.answerRec(c), fromMs, toMs)) out.add(new Due<>(c, t, t - back));
        }
        out.sort((a, b) -> Long.compare(a.atMs, b.atMs));
        return out;
    }

    /** The next dose to play after an instant (looking a whole loop ahead), or null. */
    public static Due<ReplayDose> nextDose(Clock clock, List<ReplayDose> doses, long afterMs) {
        long horizon = clock.cycleMs > 0 ? clock.cycleMs : 3650L * Clock.DAY_MS;
        List<Due<ReplayDose>> due = dosesDue(clock, doses, afterMs, afterMs + horizon);
        return due.isEmpty() ? null : due.get(0);
    }

    /** The hour a replayed check-in is about: its shifted hour, to the nearest clock hour (the Backend's hours are whole). */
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
