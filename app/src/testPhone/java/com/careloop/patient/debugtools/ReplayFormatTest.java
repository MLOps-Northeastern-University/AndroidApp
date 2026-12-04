package com.careloop.patient.debugtools;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.careloop.patient.core.pack.Answers;
import com.careloop.patient.core.pack.Pack;
import com.careloop.patient.core.pack.QuickCheckIn;
import com.careloop.patient.core.watch.AccelChunk;
import com.careloop.patient.core.watch.ChunkBuilder;
import com.careloop.patient.core.watch.WatchConfig;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPOutputStream;

/** The demo replay's manifest, day files and clock, on small made-up patients. */
public class ReplayFormatTest {
    private static final ZoneId ZONE = ZoneId.of("America/New_York");
    private static final LocalDate START = LocalDate.of(2026, 12, 4);

    // ---- helpers ----

    /** A day file: CRP1 at the rate, each segment {start ms after midnight, samples}, x = sample index, y = 1, z = 2. */
    static byte[] dayFile(int rate, long[][] segments) throws IOException {
        int samples = 0;
        for (long[] s : segments) samples += (int) s[1];
        ByteBuffer bb = ByteBuffer.allocate(16 + segments.length * 8 + samples * 6).order(ByteOrder.LITTLE_ENDIAN);
        bb.put("CRP1".getBytes(StandardCharsets.US_ASCII)).putInt(rate).putInt(4096).putInt(segments.length);
        for (long[] s : segments) {
            bb.putInt((int) s[0]).putInt((int) s[1]);
            for (int i = 0; i < s[1]; i++) bb.putShort((short) i).putShort((short) 1).putShort((short) 2);
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (GZIPOutputStream gz = new GZIPOutputStream(out)) {
            gz.write(bb.array());
        }
        return out.toByteArray();
    }

    static List<ReplayFormat.Segment> segments(int rate, long[][] segs) throws IOException {
        return ReplayFormat.readDay(new ByteArrayInputStream(dayFile(rate, segs)));
    }

    private static long ms(LocalDate d, int h, int m, int s) {
        return LocalDateTime.of(d, java.time.LocalTime.of(h, m, s)).atZone(ZONE).toInstant().toEpochMilli();
    }

    private static long sec(int h, int m, int s) { return (h * 3600L + m * 60L + s) * 1000L; }

    static JSONObject manifest(boolean withCheckIns) throws Exception {
        JSONObject p = new JSONObject().put("id", "COPS-6").put("summary", "67 M").put("side", "left").put("dbs", true)
                .put("days", new JSONArray()
                        .put(new JSONObject().put("day", 1).put("file", "days/COPS-6-day1.bin").put("bytes", 10).put("sha256", "ab").put("worn_minutes", 600))
                        .put(new JSONObject().put("day", 2).put("file", "days/COPS-6-day2.bin").put("bytes", 20).put("sha256", "cd")))
                .put("doses", new JSONArray()
                        .put(new JSONObject().put("day", 2).put("second", 8 * 3600 + 1800).put("drug", "Levodopa/Carbidopa").put("mg", 100))
                        .put(new JSONObject().put("day", 1).put("second", 12 * 3600 + 1800).put("drug", "Levodopa/Carbidopa").put("mg", 100)))
                .put("medicines", new JSONArray().put(new JSONObject().put("name", "Levodopa/Carbidopa").put("dose", "100 mg")
                        .put("times", new JSONArray().put("08:30").put("12:30"))));
        if (withCheckIns) {
            p.put("check_ins", new JSONArray()
                    // 23:00 to 24:00 of day 2, answered at 00:05 on day 3
                    .put(new JSONObject().put("day", 3).put("second", 300).put("hour_second", 23 * 3600)
                            .put("kinesia_score", JSONObject.NULL).put("asleep", true).put("tremor_score", JSONObject.NULL)
                            .put("freezing", JSONObject.NULL).put("fall", JSONObject.NULL))
                    .put(new JSONObject().put("day", 1).put("second", 11 * 3600 + 300).put("hour_second", 10 * 3600)
                            .put("kinesia_score", -2).put("asleep", false).put("tremor_score", 1)
                            .put("freezing", true).put("fall", false)));
        }
        return new JSONObject().put("format", "CRP1").put("version", 1).put("patients", new JSONArray().put(p));
    }

    private static QuickCheckIn parkinsons() throws Exception {
        File f = new File("src/main/assets/demo/packs/parkinsons.json");
        Pack pack = Pack.parse(new JSONObject(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8)));
        return QuickCheckIn.of(Collections.singletonList(pack));
    }

    // ---- manifest ----

    @Test public void parsesCheckInsInOrderWithTheirNulls() throws Exception {
        ReplayFormat.Patient p = ReplayFormat.parseManifest(manifest(true)).get(0);
        assertTrue(p.dbs);
        assertEquals("left", p.side);
        assertEquals(600, p.day(1).wornMinutes);
        assertEquals(-1, p.day(2).wornMinutes);
        assertEquals(2, p.checkIns.size());
        ReplayFormat.CheckIn first = p.checkIns.get(0);
        assertEquals(1, first.day);
        assertEquals(Integer.valueOf(-2), first.kinesia);
        assertEquals(Integer.valueOf(1), first.tremor);
        assertEquals(Boolean.TRUE, first.freezing);
        assertEquals(Boolean.FALSE, first.fall);
        ReplayFormat.CheckIn night = p.checkIns.get(1);
        assertTrue(night.asleep);
        assertNull(night.kinesia);
        assertNull(night.tremor);
        assertNull(night.freezing);
        assertNull(night.fall);
        assertEquals(2, night.hourDay());   // the hour is on the day before the answer
        // doses are sorted too
        assertEquals(1, p.doses.get(0).day);
    }

    @Test public void aManifestWithoutCheckInsStillParses() throws Exception {
        ReplayFormat.Patient p = ReplayFormat.parseManifest(manifest(false)).get(0);
        assertTrue(p.checkIns.isEmpty());
        assertEquals(2, p.doses.size());
        assertEquals(1, p.firstDay());
        assertEquals(2, p.lastDay());
        assertEquals(2, p.dayCount());
    }

    @Test public void onlyTheDemoGroupIsOffered() throws Exception {
        JSONObject m = manifest(false);
        JSONObject test = new JSONObject(m.getJSONArray("patients").getJSONObject(0).toString()).put("id", "COPS-2").put("group", "test");
        JSONObject demo = new JSONObject(m.getJSONArray("patients").getJSONObject(0).toString()).put("id", "COPS-41").put("group", "demo");
        m.getJSONArray("patients").put(test).put(demo);
        List<ReplayFormat.Patient> all = ReplayFormat.parseManifest(m);
        assertEquals(3, all.size());
        assertEquals(ReplayFormat.GROUP_DEMO, all.get(0).group);   // no group: demo, as the first manifests
        assertEquals("test", all.get(1).group);
        List<ReplayFormat.Patient> offered = ReplayFormat.demoPatients(all);
        assertEquals(2, offered.size());
        assertEquals("COPS-6", offered.get(0).id);
        assertEquals("COPS-41", offered.get(1).id);
        assertTrue(ReplayFormat.demoPatients(null).isEmpty());
    }

    @Test public void aPresetSaysWhatToSetInThePortal() throws Exception {
        ReplayFormat.Patient p = ReplayFormat.parseManifest(manifest(false)).get(0);
        assertEquals("In the portal: Levodopa/Carbidopa 100 mg at 08:30, 12:30. Left side.", DemoPresets.prescription(p));
        assertEquals("67 M · tremor dominant", DemoPresets.shortSummary("67 M · tremor dominant · 8 days"));
        assertEquals("67 M", DemoPresets.shortSummary("67 M"));
    }

    @Test public void aDayFileReadsBackAndATruncatedOneFails() throws Exception {
        List<ReplayFormat.Segment> segs = segments(50, new long[][]{{1000, 3}, {5000, 2}});
        assertEquals(2, segs.size());
        assertEquals(50, segs.get(0).rateHz);
        assertEquals(4096, segs.get(0).countsPerG);
        assertEquals(3, segs.get(0).samples());
        assertEquals(1040.0, segs.get(0).timeMs(2), 1e-9);
        assertEquals(1060, segs.get(0).endMs());
        assertEquals(1, segs.get(1).xyz[3]);   // x of the second sample
        byte[] whole = dayFile(50, new long[][]{{0, 100}});
        ByteArrayOutputStream cut = new ByteArrayOutputStream();
        try (GZIPOutputStream gz = new GZIPOutputStream(cut)) {
            byte[] raw = new java.util.zip.GZIPInputStream(new ByteArrayInputStream(whole)).readAllBytes();
            gz.write(raw, 0, raw.length - 10);
        }
        try {
            ReplayFormat.readDay(new ByteArrayInputStream(cut.toByteArray()));
            fail("a truncated file must not read");
        } catch (IOException expected) {
            // good
        }
    }

    // ---- the clock ----

    @Test public void theFirstDayPlaysOnTheStartDateAtItsOwnTimes() throws Exception {
        ReplayFormat.Patient p = ReplayFormat.parseManifest(manifest(true)).get(0);
        ReplayFormat.Clock c = new ReplayFormat.Clock(START, p.firstDay(), ZONE);
        assertEquals(ms(START, 0, 0, 0), c.dayStartMs(1));
        assertEquals(ms(START.plusDays(1), 0, 0, 0), c.dayStartMs(2));
        assertEquals(1, c.dayAt(ms(START, 23, 59, 59)));
        assertEquals(2, c.dayAt(ms(START.plusDays(1), 0, 0, 0)));
        assertEquals(ms(START, 12, 30, 0), c.doseMs(p.doses.get(0)));
        assertEquals(ms(START.plusDays(1), 8, 30, 0), c.doseMs(p.doses.get(1)));
        ReplayFormat.CheckIn night = p.checkIns.get(1);
        assertEquals(ms(START.plusDays(2), 0, 5, 0), c.checkInMs(night));
        assertEquals(ms(START.plusDays(1), 23, 0, 0), c.hourMs(night));
        ReplayFormat.CheckIn first = p.checkIns.get(0);
        assertEquals(ms(START, 10, 0, 0), c.hourMs(first));
        assertEquals(ms(START, 11, 5, 0), c.checkInMs(first));
        // The last day ends at midnight, but the night's check-in comes 5 minutes later, so the replay waits for it
        assertEquals(ms(START.plusDays(2), 0, 5, 1), c.endMs(p));
    }

    @Test public void samplesInAnIntervalAt50Hz() throws Exception {
        List<ReplayFormat.Segment> day = segments(50, new long[][]{{sec(10, 0, 0), 1000}});
        ReplayFormat.Clock c = new ReplayFormat.Clock(START, 0, ZONE);
        List<Double> times = new ArrayList<>();
        int n = ReplayFormat.samplesBetween(c, ms(START, 10, 0, 1), ms(START, 10, 0, 2), d -> d == 0 ? day : null,
                (t, x, y, z, cpg) -> times.add(t));
        assertEquals(50, n);
        assertEquals(ms(START, 10, 0, 1) + 20.0, times.get(0), 1e-6);   // after the start, not at it
        assertEquals(ms(START, 10, 0, 2), times.get(49), 1e-6);        // up to and with the end
        // the next interval goes on from there with no sample twice
        List<Double> next = new ArrayList<>();
        ReplayFormat.samplesBetween(c, ms(START, 10, 0, 2), ms(START, 10, 0, 3), d -> day, (t, x, y, z, cpg) -> next.add(t));
        assertEquals(ms(START, 10, 0, 2) + 20.0, next.get(0), 1e-6);
        // nothing before the segment or after it
        assertEquals(0, ReplayFormat.samplesBetween(c, ms(START, 9, 0, 0), ms(START, 9, 59, 59), d -> day, (t, x, y, z, cpg) -> {}));
        assertEquals(0, ReplayFormat.samplesBetween(c, ms(START, 10, 0, 20), ms(START, 11, 0, 0), d -> day, (t, x, y, z, cpg) -> {}));
    }

    @Test public void aSegmentGapGivesNoSamplesAndTwoChunks() throws Exception {
        // 10 s worn, 20 s off the wrist, 10 s worn
        List<ReplayFormat.Segment> day = segments(50, new long[][]{{sec(10, 0, 0), 500}, {sec(10, 0, 30), 500}});
        ReplayFormat.Clock c = new ReplayFormat.Clock(START, 0, ZONE);
        List<Double> times = new ArrayList<>();
        List<AccelChunk> chunks = new ArrayList<>();
        ChunkBuilder b = new ChunkBuilder(WatchConfig.DEFAULT, chunks::add);
        int n = ReplayFormat.samplesBetween(c, ms(START, 10, 0, 5), ms(START, 10, 0, 35), d -> day, (t, x, y, z, cpg) -> {
            times.add(t);
            double g = ChunkBuilder.STANDARD_GRAVITY / cpg;
            b.add(t, x * g, y * g, z * g);
        });
        b.flush();
        assertEquals(249 + 251, n);
        for (double t : times) {
            assertFalse("no sample in the gap", t > ms(START, 10, 0, 10) && t < ms(START, 10, 0, 30));
        }
        assertEquals(2, chunks.size());
        AccelChunk worn1 = chunks.get(0), worn2 = chunks.get(1);
        assertEquals(100, worn1.rateHz);   // ChunkBuilder resamples the 50 Hz file onto the plan's 100 Hz grid
        assertTrue(worn1.endMs() <= ms(START, 10, 0, 10));
        assertTrue(worn2.startMs >= ms(START, 10, 0, 30));
        assertEquals(500, worn2.samples(), 2);
    }

    @Test public void anIntervalAcrossMidnightReadsTheNextDaysFile() throws Exception {
        Map<Integer, List<ReplayFormat.Segment>> days = new HashMap<>();
        days.put(0, segments(50, new long[][]{{sec(23, 59, 50), 500}}));   // up to midnight
        days.put(1, segments(50, new long[][]{{0, 500}}));                  // from midnight
        ReplayFormat.Clock c = new ReplayFormat.Clock(START, 0, ZONE);
        List<Integer> loads = new ArrayList<>();
        List<Double> times = new ArrayList<>();
        int n = ReplayFormat.samplesBetween(c, ms(START, 23, 59, 55), ms(START.plusDays(1), 0, 0, 5), d -> {
            loads.add(d);
            return days.get(d);
        }, (t, x, y, z, cpg) -> times.add(t));
        assertEquals(Arrays.asList(0, 1), loads);
        assertEquals(249 + 251, n);
        for (int i = 1; i < times.size(); i++) assertTrue(times.get(i) > times.get(i - 1));
        assertEquals(ms(START.plusDays(1), 0, 0, 0), times.get(249), 1e-6);   // day 1's first sample at midnight
        assertEquals(ms(START.plusDays(1), 0, 0, 5), times.get(times.size() - 1), 1e-6);
    }

    @Test public void dosesAndCheckInsDueBetweenTwoInstants() throws Exception {
        ReplayFormat.Patient p = ReplayFormat.parseManifest(manifest(true)).get(0);
        ReplayFormat.Clock c = new ReplayFormat.Clock(START, p.firstDay(), ZONE);
        long dose1 = ms(START, 12, 30, 0);
        assertEquals(1, ReplayFormat.dosesDue(c, p.doses, dose1 - 60_000, dose1).size());   // at the end: due
        assertEquals(0, ReplayFormat.dosesDue(c, p.doses, dose1, dose1 + 60_000).size());   // at the start: already sent
        assertEquals(2, ReplayFormat.dosesDue(c, p.doses, ms(START, 0, 0, 0), ms(START.plusDays(2), 0, 0, 0)).size());
        assertEquals(0, ReplayFormat.dosesDue(c, p.doses, ms(START, 13, 0, 0), ms(START.plusDays(1), 8, 0, 0)).size());
        List<ReplayFormat.Due<ReplayFormat.CheckIn>> due = ReplayFormat.checkInsDue(c, p.checkIns, ms(START.plusDays(1), 23, 0, 0),
                ms(START.plusDays(2), 0, 10, 0));
        assertEquals(1, due.size());
        assertTrue(due.get(0).item.asleep);
        assertEquals(ms(START.plusDays(1), 23, 0, 0), due.get(0).hourMs);
        assertEquals(1, ReplayFormat.checkInsDue(c, p.checkIns, ms(START, 11, 0, 0), ms(START, 11, 5, 0)).size());
        assertEquals(ms(START.plusDays(1), 8, 30, 0), ReplayFormat.nextDose(c, p.doses, dose1).atMs);
        assertNull(ReplayFormat.nextDose(c, p.doses, ms(START.plusDays(1), 9, 0, 0)));
    }

    // ---- the live replay: the first sample plays when Start is pressed ----

    /** Day 0 worn from 16:42 (the watch was put on then), a full day 1, a dose 2 h in, a check-in before the watch. */
    private static ReplayFormat.Patient liveManifest() throws Exception {
        JSONObject p = new JSONObject().put("id", "COPS-41").put("days", new JSONArray()
                        .put(new JSONObject().put("day", 0).put("file", "d0").put("bytes", 1).put("sha256", "a"))
                        .put(new JSONObject().put("day", 1).put("file", "d1").put("bytes", 1).put("sha256", "b")))
                .put("doses", new JSONArray().put(new JSONObject().put("day", 0).put("second", 18 * 3600 + 42 * 60)
                        .put("drug", "Levodopa").put("mg", 100)))
                .put("check_ins", new JSONArray()
                        .put(new JSONObject().put("day", 0).put("second", 16 * 3600 + 5 * 60).put("hour_second", 15 * 3600)
                                .put("kinesia_score", 0).put("asleep", false))
                        .put(new JSONObject().put("day", 0).put("second", 18 * 3600 + 5 * 60).put("hour_second", 17 * 3600)
                                .put("kinesia_score", -1).put("asleep", false)));
        return ReplayFormat.parseManifest(new JSONObject().put("format", "CRP1").put("patients", new JSONArray().put(p))).get(0);
    }

    @Test public void theFirstSamplePlaysWhenStartIsPressed() throws Exception {
        ReplayFormat.Patient p = liveManifest();
        Map<Integer, List<ReplayFormat.Segment>> days = new HashMap<>();
        days.put(0, segments(50, new long[][]{{sec(16, 42, 0), 50 * 3600}}));   // 16:42 to 17:42
        days.put(1, segments(50, new long[][]{{sec(7, 0, 0), 500}}));
        long first = ReplayFormat.firstSampleRec(p, d -> {
            List<long[]> out = new ArrayList<>();
            for (ReplayFormat.Segment s : days.get(d)) out.add(new long[]{s.startMs, s.endMs()});
            return out;
        });
        assertEquals(sec(16, 42, 0), first);
        long start = ms(START, 2, 12, 0);   // pressed at 02:12 at night: it plays at once anyway
        ReplayFormat.Clock c = ReplayFormat.Clock.live(p, start, first, ZONE);
        List<Double> times = new ArrayList<>();
        ReplayFormat.samplesBetween(c, start - 1, start + 1000, days::get, (t, x, y, z, cpg) -> times.add(t));
        assertEquals(start, times.get(0), 1e-6);              // the first sample, now
        assertEquals(51, times.size());                       // and a second of them at 50 Hz
        assertEquals(1, c.dayAt(start) + 1);                  // recording day 1 ...
        assertEquals("recording day 1, 16:42", ReplayFormat.recordingLabel(c.recAt(start),
                ReplayFormat.recordingTime(c.recAt(start)).toString()));
        // day 1's 07:00 plays 14 h 18 min after the start
        List<Double> later = new ArrayList<>();
        long day1 = start + (24 * 60 - 16 * 60 - 42 + 7 * 60) * 60_000L;
        ReplayFormat.samplesBetween(c, day1 - 1, day1, days::get, (t, x, y, z, cpg) -> later.add(t));
        assertEquals(1, later.size());
        assertEquals(day1, later.get(0), 1e-6);
    }

    @Test public void aDoseTwoHoursIntoTheRecordingFiresTwoHoursAfterStart() throws Exception {
        ReplayFormat.Patient p = liveManifest();
        long start = ms(START, 2, 12, 0);
        ReplayFormat.Clock c = ReplayFormat.Clock.live(p, start, sec(16, 42, 0), ZONE);
        long twoHours = start + 2 * 3_600_000L;
        assertTrue(ReplayFormat.dosesDue(c, p.doses, start, twoHours - 1).isEmpty());
        List<ReplayFormat.Due<ReplayFormat.ReplayDose>> due = ReplayFormat.dosesDue(c, p.doses, twoHours - 1, twoHours);
        assertEquals(1, due.size());
        assertEquals(twoHours, due.get(0).atMs);
        // the check-in of 15:00 to 16:00 came before the watch was on: it never plays; the 17:00 one at 18:05 does
        List<ReplayFormat.Due<ReplayFormat.CheckIn>> answers = ReplayFormat.checkInsDue(c, p.checkIns, start, twoHours);
        assertEquals(1, answers.size());
        assertEquals(start + (83 * 60_000L), answers.get(0).atMs);          // 18:05 is 1 h 23 min after 16:42
        assertEquals(answers.get(0).atMs - 65 * 60_000L, answers.get(0).hourMs);
        assertEquals(Integer.valueOf(-1), answers.get(0).item.kinesia);
    }

    @Test public void atTheEndItPlaysAgainFromTheFirstSample() throws Exception {
        ReplayFormat.Patient p = liveManifest();
        long start = ms(START, 2, 12, 0);
        long first = sec(16, 42, 0);
        ReplayFormat.Clock c = ReplayFormat.Clock.live(p, start, first, ZONE);
        assertEquals(2 * ReplayFormat.Clock.DAY_MS - first, c.cycleMs);   // to the end of day 1
        assertEquals(Long.MAX_VALUE, c.endMs(p));                         // it loops for as long as it runs
        long again = start + c.cycleMs;
        assertEquals(1, c.cycleAt(again));
        assertEquals(first, c.recAt(again));
        List<ReplayFormat.Due<ReplayFormat.ReplayDose>> due = ReplayFormat.dosesDue(c, p.doses, again, again + 2 * 3_600_000L);
        assertEquals(1, due.size());
        assertEquals(again + 2 * 3_600_000L, due.get(0).atMs);
        Map<Integer, List<ReplayFormat.Segment>> days = new HashMap<>();
        days.put(0, segments(50, new long[][]{{first, 500}}));
        List<Double> times = new ArrayList<>();
        ReplayFormat.samplesBetween(c, again - 1, again + 100, days::get, (t, x, y, z, cpg) -> times.add(t));
        assertEquals(again, times.get(0), 1e-6);
        assertEquals(again + 2 * 3_600_000L, ReplayFormat.nextDose(c, p.doses, again).atMs);
    }

    @Test public void aReplayedCheckInIsAboutTheNearestWholeHour() {
        assertEquals(ms(START, 3, 0, 0), ReplayFormat.nearestHour(ms(START, 2, 48, 0)));
        assertEquals(ms(START, 2, 0, 0), ReplayFormat.nearestHour(ms(START, 2, 18, 0)));
    }

    // ---- scores to the pack's options ----

    @Test public void scoresBecomeThePacksOptions() throws Exception {
        QuickCheckIn q = parkinsons();
        Answers a = q.answers(ReplayFormat.reply(new ReplayFormat.CheckIn(0, 3900, 0, -2, false, 2, true, false)));
        assertEquals("Discomforting akinesia (stiff and slow)", a.get("kinesia"));
        assertEquals("Severe", a.get("tremor"));
        assertEquals("Yes", a.get("freezing"));
        assertEquals("No", a.get("fall"));
        assertTrue(a.problems(q.pack.questions).isEmpty());
        for (int s = -3; s <= 3; s++) {
            Answers k = q.answers(ReplayFormat.reply(new ReplayFormat.CheckIn(0, 3900, 0, s, false, null, null, null)));
            assertEquals(Integer.valueOf(s), q.kinesia.scores.get(q.kinesia.options.indexOf((String) k.get("kinesia"))));
            assertEquals(1, k.asMap().size());   // unanswered questions are left out
        }
    }

    @Test public void asleepIsThePacksAsleepOptionAlone() throws Exception {
        QuickCheckIn q = parkinsons();
        Answers a = q.answers(ReplayFormat.reply(new ReplayFormat.CheckIn(0, 3900, 0, null, true, null, null, null)));
        assertEquals("Asleep", a.get("kinesia"));
        assertEquals(1, a.asMap().size());
        // a diary that scores an hour asleep still sends Asleep, not the score
        Answers b = q.answers(ReplayFormat.reply(new ReplayFormat.CheckIn(0, 3900, 0, 1, true, 0, null, null)));
        assertEquals("Asleep", b.get("kinesia"));
        assertEquals("None", b.get("tremor"));
    }

    @Test public void freezingAndFallOnlyWhenThePackAsksThem() throws Exception {
        JSONArray scores = new JSONArray();
        JSONArray options = new JSONArray();
        for (int s = -3; s <= 3; s++) {
            options.put("k" + s);
            scores.put(s);
        }
        options.put("Asleep");
        scores.put(JSONObject.NULL);
        JSONObject pack = new JSONObject().put("id", "hourly").put("version", 1)
                .put("questionnaire", new JSONObject().put("period", "hour").put("questions", new JSONArray()
                        .put(new JSONObject().put("id", "kinesia").put("type", "choice").put("options", options).put("scores", scores))));
        QuickCheckIn q = QuickCheckIn.of(Collections.singletonList(Pack.parse(pack)));
        Answers a = q.answers(ReplayFormat.reply(new ReplayFormat.CheckIn(0, 3900, 0, 1, false, 2, true, true)));
        assertEquals("k1", a.get("kinesia"));
        assertEquals(1, a.asMap().size());
    }

    @Test public void dosesMatchThePrescriptionByName() {
        List<String> meds = Arrays.asList("Ropinirole", "Levodopa/Carbidopa");
        assertEquals(1, ReplayFormat.matchMedicine("L-Dopa/Carbidopa", meds));
        assertEquals(0, ReplayFormat.matchMedicine("Ropinirole", meds));
        assertEquals(-1, ReplayFormat.matchMedicine("Amantadine", meds));
    }
}
