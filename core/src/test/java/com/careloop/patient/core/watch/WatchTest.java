package com.careloop.patient.core.watch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.careloop.patient.core.contract.Fixtures;
import com.careloop.patient.core.plan.BackendPlan;
import com.careloop.patient.core.plan.CarePlan;
import com.careloop.patient.core.reading.DataCheck;

import org.json.JSONObject;
import org.junit.Test;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** The watch path on the phone and the watch: settings, the chunk format, cutting events into chunks, wear time. */
public class WatchTest {
    private static final double G = ChunkBuilder.STANDARD_GRAVITY;
    private static final long T0 = Instant.parse("2026-11-14T15:03:00Z").toEpochMilli();   // 10:03 in New York

    @Test public void defaultsAreTheTrainingDatas() {
        WatchConfig c = WatchConfig.parse(null);
        assertEquals(100, c.rateHz);   // COPS
        assertEquals(10, c.chunkMinutes);
        assertEquals(60_000, c.samplesPerChunk());
        assertEquals(WatchConfig.MOST_AFFECTED, c.wrist);
        assertTrue(c.recordsAt(LocalTime.of(6, 0)));
        assertFalse(c.recordsAt(LocalTime.of(23, 0)));
        assertFalse(c.recordsAt(LocalTime.of(2, 30)));
    }

    @Test public void theCarePlanCanChangeEachSettingAndBadValuesKeepTheDefault() throws Exception {
        WatchConfig c = WatchConfig.parse(new JSONObject("{\"rate_hz\": 50, \"chunk_minutes\": 5, \"from\": \"07:30\","
                + " \"to\": \"22:00\", \"wrist\": \"left\"}"));
        assertEquals(50, c.rateHz);
        assertEquals(5, c.chunkMinutes);
        assertEquals(LocalTime.of(7, 30), c.from);
        assertEquals(WatchConfig.LEFT, c.wrist);
        WatchConfig bad = WatchConfig.parse(new JSONObject("{\"rate_hz\": 5000, \"chunk_minutes\": 0, \"from\": \"7\", \"wrist\": \"ankle\"}"));
        assertEquals(WatchConfig.DEFAULT.rateHz, bad.rateHz);
        assertEquals(WatchConfig.DEFAULT.chunkMinutes, bad.chunkMinutes);
        assertEquals(WatchConfig.DEFAULT.from, bad.from);
        assertEquals(WatchConfig.MOST_AFFECTED, bad.wrist);
        assertEquals(c.rateHz, WatchConfig.parse(c.toJson()).rateHz);   // what the phone sends the watch reads back
        WatchConfig night = WatchConfig.parse(new JSONObject("{\"from\": \"22:00\", \"to\": \"06:00\"}"));
        assertTrue(night.recordsAt(LocalTime.of(23, 0)));
        assertFalse(night.recordsAt(LocalTime.of(12, 0)));
    }

    @Test public void aChunkSurvivesEncodingAndClipsToTheSensorRange() throws Exception {
        short[] xyz = {AccelChunk.toCounts(0.5, 4096), AccelChunk.toCounts(-1.0, 4096), AccelChunk.toCounts(9.5, 4096),
                AccelChunk.toCounts(0.0, 4096), AccelChunk.toCounts(-12.0, 4096), AccelChunk.toCounts(1.0, 4096)};
        AccelChunk c = new AccelChunk(T0, 100, 4096, xyz);
        AccelChunk back = AccelChunk.decode(c.encode());
        assertEquals(T0, back.startMs);
        assertEquals(2, back.samples());
        assertEquals(T0 + 20, back.endMs());
        assertEquals(0.5, back.g(0, 0), 1e-9);
        assertEquals(8.0, back.g(0, 2), 1e-3);    // 9.5 g is clipped to the 8 g range
        assertEquals(-8.0, back.g(1, 1), 1e-3);
        assertEquals(c.clientId(), back.clientId());
    }

    @Test public void bytesThatAreNotAChunkAreRefused() {
        for (byte[] bad : new byte[][] {new byte[0], "not gzip".getBytes(), new AccelChunk(T0, 100, 4096, new short[3]).encode()}) {
            if (bad.length > 20) bad[bad.length - 1] ^= 0x55;   // a cut or changed file fails its gzip check
            try {
                AccelChunk.decode(bad);
                fail("decoded a broken chunk");
            } catch (IOException expected) {
                // as it should
            }
        }
    }

    /** Events every 9 to 11 ms from 10:03 to 10:25:30, a straight line on x: the grid lands on the line. */
    @Test public void eventsBecomeChunksOnTheClocksBoundaries() {
        List<AccelChunk> out = new ArrayList<>();
        ChunkBuilder b = new ChunkBuilder(WatchConfig.DEFAULT, out::add);
        double t = T0;
        int k = 0;
        while (t < T0 + 22.5 * 60_000) {
            double gx = ((t - T0) / 60_000.0) * 0.1;   // 0.1 g more each minute
            b.add(t, gx * G, 0, G);
            t += 9 + (k++ % 3);
        }
        b.flush();
        assertEquals(3, out.size());
        assertEquals(T0, out.get(0).startMs);                            // 10:03
        assertEquals(T0 + 7 * 60_000, out.get(0).endMs());               // ends at 10:10
        assertEquals(60_000, out.get(1).samples());                      // 10:10 to 10:20, whole
        assertEquals(T0 + 17 * 60_000, out.get(2).startMs);              // 10:20
        AccelChunk mid = out.get(1);
        double minute = (mid.startMs + 300_000 - T0) / 60_000.0;         // 5 minutes in
        assertEquals(minute * 0.1, mid.g(30_000, 0), 1e-3);
        assertEquals(1.0, mid.g(30_000, 2), 1e-3);
    }

    @Test public void aGapEndsTheChunkInsteadOfMakingUpSamples() {
        List<AccelChunk> out = new ArrayList<>();
        ChunkBuilder b = new ChunkBuilder(WatchConfig.DEFAULT, out::add);
        for (int i = 0; i < 1000; i++) b.add(T0 + i * 10.0, 0, 0, G);
        for (int i = 0; i < 1000; i++) b.add(T0 + 15_000 + i * 10.0, 0, 0, G);   // 5 seconds later
        b.flush();
        assertEquals(2, out.size());
        assertTrue(out.get(0).endMs() <= T0 + 10_000);
        assertEquals(T0 + 15_000, out.get(1).startMs);
    }

    @Test public void aStillWatchIsNotWorn() {
        AccelChunk still = synthetic(600, (i, axis) -> axis == 2 ? 1.0 : 0.0);
        assertEquals(1.0, WearTime.stillFraction(still), 1e-9);
        assertEquals(0, WearTime.wornMinutes(still));
        AccelChunk moving = synthetic(600, (i, axis) -> axis == 2 ? 1.0 + 0.2 * Math.sin(2 * Math.PI * 1.5 * i / 100.0) : 0.0);
        assertTrue(WearTime.stillFraction(moving) < 0.1);
        assertEquals(10, WearTime.wornMinutes(moving));
    }

    @Test public void theUploadCarriesTheChunkAndItsChecksum() throws Exception {
        AccelChunk c = synthetic(60, (i, axis) -> axis == 2 ? 1.0 : 0.01 * (i % 7));
        byte[] enc = c.encode();
        JSONObject d = WatchUpload.describe(c, enc, "watch/abc.bin", WatchConfig.MOST_AFFECTED, 1);
        JSONObject body = WatchUpload.body(d, enc);
        assertFalse(body.has("file"));
        assertEquals("g", body.getString("units"));
        assertEquals(c.samples(), body.getInt("samples"));
        AccelChunk sent = AccelChunk.decode(java.util.Base64.getDecoder().decode(body.getString("data")));
        assertEquals(c.clientId(), sent.clientId());
        try {
            WatchUpload.body(d, synthetic(60, (i, axis) -> 0.0).encode());
            fail("a different file was sent under this description");
        } catch (IllegalArgumentException expected) {
            // as it should
        }
    }

    @Test public void aParkinsonsPlanRecordsTheWatch() throws Exception {
        CarePlan pd = CarePlan.parse(BackendPlan.toAppShape(Fixtures.load("care_plan_response.json"),
                ZoneId.of("America/New_York"), Instant.parse("2026-11-14T15:00:00Z")));
        assertTrue(pd.wantsWatch());
        assertEquals(WatchConfig.DEFAULT.rateHz, pd.settings.watch.rateHz);
        assertFalse(CarePlan.parse(Fixtures.load("care_plan.json")).wantsWatch());   // the diabetes demo does not
    }

    @Test public void noWatchMovementForTwoHoursIsADataProblem() {
        Instant now = Instant.parse("2026-11-14T16:00:00Z");
        DataCheck.Inputs in = new DataCheck.Inputs();
        in.now = now;
        in.packMetrics = Collections.emptyList();
        in.watchWanted = true;
        in.watchRecordingNow = true;
        in.lastWatchChunk = now.minus(Duration.ofMinutes(30));
        assertTrue(DataCheck.find(in).isEmpty());
        in.lastWatchChunk = now.minus(Duration.ofHours(3));
        assertEquals(DataCheck.NO_WATCH_MOVEMENT, DataCheck.find(in).get(0).code);
        in.watchRecordingNow = false;   // at night nothing is expected
        assertTrue(DataCheck.find(in).isEmpty());
    }

    private interface Signal { double g(int i, int axis); }

    private static AccelChunk synthetic(int seconds, Signal s) {
        int n = seconds * 100;
        short[] xyz = new short[n * 3];
        for (int i = 0; i < n; i++) for (int a = 0; a < 3; a++) xyz[i * 3 + a] = AccelChunk.toCounts(s.g(i, a), 4096);
        return new AccelChunk(T0, 100, 4096, xyz);
    }

    @Test public void recordingStartsAndStopsAtTheConfiguredHours() {
        ZoneId ny = ZoneId.of("America/New_York");
        WatchConfig day = WatchConfig.DEFAULT;   // 06:00 to 23:00
        assertEquals(java.time.ZonedDateTime.of(2026, 11, 14, 23, 0, 0, 0, ny),
                day.nextChange(java.time.ZonedDateTime.of(2026, 11, 14, 10, 3, 0, 0, ny)));
        assertEquals(java.time.ZonedDateTime.of(2026, 11, 15, 6, 0, 0, 0, ny),
                day.nextChange(java.time.ZonedDateTime.of(2026, 11, 14, 23, 0, 0, 0, ny)));
        WatchConfig night = new WatchConfig(100, 10, LocalTime.of(22, 0), LocalTime.of(2, 0), WatchConfig.LEFT);
        assertTrue(night.recordsAt(LocalTime.of(1, 0)));
        assertEquals(java.time.ZonedDateTime.of(2026, 11, 15, 2, 0, 0, 0, ny),
                night.nextChange(java.time.ZonedDateTime.of(2026, 11, 15, 1, 0, 0, 0, ny)));
        WatchConfig always = new WatchConfig(100, 10, LocalTime.of(6, 0), LocalTime.of(6, 0), WatchConfig.LEFT);
        assertEquals(null, always.nextChange(java.time.ZonedDateTime.of(2026, 11, 15, 1, 0, 0, 0, ny)));
    }

    @Test public void chunkNamesAreTheSameOnTheWatchAndThePhone() {
        AccelChunk c = new AccelChunk(T0, 100, WatchConfig.COUNTS_PER_G, new short[300]);
        String name = DataLayer.chunkName(c.clientId());
        assertFalse(name.contains(":"));
        assertEquals(T0, DataLayer.startOf(name));
        assertEquals(-1, DataLayer.startOf("notes_1"));
    }
}
