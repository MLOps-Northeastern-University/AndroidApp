package com.careloop.patient.core.watch;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.GZIPInputStream;

/** The phone as a sensor: chunk packing, the 50 ms gap rule, timestamps, the axis turn, the orientation rule, the demo numbers. */
public class PhoneTrackingTest {
    private static final double G = ChunkBuilder.STANDARD_GRAVITY;
    private static final long T0 = Instant.parse("2026-11-14T15:00:00Z").toEpochMilli();   // on a chunk boundary

    private static ChunkBuilder phoneBuilder(List<AccelChunk> out) {
        return new ChunkBuilder(WatchConfig.DEFAULT, out::add, ChunkBuilder.PHONE_MAX_GAP_MS);
    }

    // ---- chunk packing ----

    @Test public void aPhoneChunkSurvivesPackingAndMatchesTheBackendsHeader() throws Exception {
        List<AccelChunk> out = new ArrayList<>();
        ChunkBuilder b = phoneBuilder(out);
        for (int i = 0; i < 3000; i++) b.add(T0 + i * 10.0, 0.5 * G, -0.25 * G, 1.0 * G);   // 30 s at 100 Hz
        b.flush();
        assertEquals(1, out.size());
        AccelChunk c = out.get(0);
        byte[] bytes = c.encode();

        // Read it the way Backend/app/watch.py does: gunzip, then struct "<4sqhhi", then int16 x, y, z.
        byte[] raw = gunzip(bytes);
        ByteBuffer h = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
        byte[] magic = new byte[4];
        h.get(magic);
        assertArrayEquals(new byte[]{'C', 'L', 'A', '1'}, magic);
        assertEquals(c.startMs, h.getLong());
        assertEquals(100, h.getShort());
        assertEquals(WatchConfig.COUNTS_PER_G, h.getShort());
        int n = h.getInt();
        assertEquals(c.samples(), n);
        assertEquals(4 + 8 + 2 + 2 + 4 + n * 6, raw.length);
        assertEquals(Math.round(0.5 * WatchConfig.COUNTS_PER_G), h.getShort());
        assertEquals(Math.round(-0.25 * WatchConfig.COUNTS_PER_G), h.getShort());
        assertEquals(WatchConfig.COUNTS_PER_G, h.getShort());

        AccelChunk back = AccelChunk.decode(bytes);
        assertEquals(c.startMs, back.startMs);
        assertEquals(c.samples(), back.samples());
        assertEquals(c.clientId(), back.clientId());
        assertEquals(0.5, back.g(100, 0), 1e-3);
        assertEquals(-0.25, back.g(100, 1), 1e-3);
        assertEquals(1.0, back.g(100, 2), 1e-3);
    }

    @Test public void valuesPastEightGAreClippedAfterABias() throws Exception {
        List<AccelChunk> out = new ArrayList<>();
        ChunkBuilder b = phoneBuilder(out);
        for (int i = 0; i < 500; i++) b.add(T0 + i * 10.0, 20 * G, -20 * G, 0);
        b.flush();
        AccelChunk c = AccelChunk.decode(out.get(0).encode());
        assertEquals(8.0, c.g(10, 0), 1e-3);
        assertEquals(-8.0, c.g(10, 1), 1e-3);
    }

    // ---- gap splitting at 50 ms ----

    @Test public void aGapOverFiftyMillisecondsSplitsThePhonePathWithoutMakingUpSamples() {
        List<AccelChunk> out = new ArrayList<>();
        ChunkBuilder b = phoneBuilder(out);
        for (int i = 0; i < 1000; i++) b.add(T0 + i * 10.0, 0, 0, G);
        long resume = T0 + 9990 + 60;   // 60 ms after the last event
        for (int i = 0; i < 1000; i++) b.add(resume + i * 10.0, 0, 0, G);
        b.flush();
        assertEquals(2, out.size());
        assertTrue("nothing is made up inside the gap", out.get(0).endMs() <= T0 + 10_000);
        assertTrue(out.get(1).startMs >= resume);
    }

    @Test public void aGapOfFiftyMillisecondsOrLessIsNotSplit() {
        List<AccelChunk> out = new ArrayList<>();
        ChunkBuilder b = phoneBuilder(out);
        for (int i = 0; i < 500; i++) b.add(T0 + i * 10.0, 0, 0, G);
        long resume = T0 + 4990 + 50;
        for (int i = 0; i < 500; i++) b.add(resume + i * 10.0, 0, 0, G);
        b.flush();
        assertEquals(1, out.size());
    }

    @Test public void theWatchesBuilderStillBridgesWhatThePhonesDoesNot() {
        List<AccelChunk> phone = new ArrayList<>(), watch = new ArrayList<>();
        ChunkBuilder p = phoneBuilder(phone), w = new ChunkBuilder(WatchConfig.DEFAULT, watch::add);
        for (ChunkBuilder b : new ChunkBuilder[]{p, w}) {
            for (int i = 0; i < 300; i++) b.add(T0 + i * 10.0, 0, 0, G);
            for (int i = 0; i < 300; i++) b.add(T0 + 2990 + 200 + i * 10.0, 0, 0, G);   // a 200 ms gap
            b.flush();
        }
        assertEquals(2, phone.size());
        assertEquals(1, watch.size());
    }

    // ---- timestamps ----

    @Test public void theClockOffsetTurnsBootTimeIntoWallTime() {
        long bootToWall = 1_760_000_000_000L;
        long nowElapsed = 5_000_000_000L;   // 5 s since boot
        ClockOffset c = new ClockOffset();
        assertFalse(c.hasOffset());
        assertFalse(c.observe(ClockOffset.measure(bootToWall + 5000, nowElapsed)));
        assertTrue(c.hasOffset());
        assertEquals(bootToWall + 4000.0, c.wallMs(4_000_000_000L), 1e-6);
    }

    @Test public void smallOffsetNoiseKeepsTheOldOffsetAndABigShiftEndsTheChunk() {
        ClockOffset c = new ClockOffset();
        c.observe(1000.0);
        assertFalse(c.observe(1000.0 + 19.9));
        assertEquals(1000.0 + 1.0, c.wallMs(1_000_000L), 1e-9);   // still the first offset
        assertFalse(c.observe(1000.0 - 20.0));                     // exactly the limit is not over it
        assertTrue(c.observe(1000.0 + 20.1));
        assertEquals(1020.1 + 1.0, c.wallMs(1_000_000L), 1e-9);    // now the new one
    }

    @Test public void aShiftedClockMakesTwoChunksWithNoJumpInsideEither() {
        List<AccelChunk> out = new ArrayList<>();
        ChunkBuilder b = phoneBuilder(out);
        ClockOffset clock = new ClockOffset();
        double offset = T0;
        for (int i = 0; i < 1000; i++) {
            long nanos = i * 10_000_000L;
            if (i == 500) offset += 3000;   // the wall clock is set forward 3 s
            if (clock.observe(offset)) b.flush();
            b.add(clock.wallMs(nanos), 0, 0, G);
        }
        b.flush();
        assertEquals(2, out.size());
        assertEquals(T0 + 4990, out.get(0).endMs() - 10, 11);
        assertTrue(out.get(1).startMs >= T0 + 5000 + 3000 - 10);
    }

    // ---- axis turn ----

    @Test public void thePhoneTurnIsARotationAndKeepsHandedness() {
        assertEquals(1.0, AxisRemap.PHONE.determinant(), 1e-12);
        assertEquals(1.0, AxisRemap.determinant(AxisRemap.PHONE_BACK_OF_HAND), 1e-12);
    }

    @Test public void aMirrorIsRefused() {
        double[][] swapOnly = {{0, 1, 0}, {1, 0, 0}, {0, 0, 1}};   // X = phone y, Y = phone x: determinant -1
        try {
            new AxisRemap(swapOnly);
            fail("a mirror must be refused");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("mirror"));
        }
        try {
            new AxisRemap(new double[][]{{0, 1, 0}, {-1, 0, 0}, {0, 0, -1}});   // one sign changed alone
            fail("a single sign change is a mirror");
        } catch (IllegalArgumentException expected) {
            // refused
        }
        try {
            new AxisRemap(new double[][]{{2, 0, 0}, {0, 1, 0}, {0, 0, 1}});
            fail("a scale is not a turn");
        } catch (IllegalArgumentException expected) {
            // refused
        }
    }

    @Test public void signsChangedInPairsStayARotation() {
        AxisRemap r = new AxisRemap(new double[][]{{0, -1, 0}, {1, 0, 0}, {0, 0, 1}});
        assertEquals(1.0, r.determinant(), 1e-12);
        r = new AxisRemap(new double[][]{{0, 1, 0}, {-1, 0, 0}, {0, 0, 1}});
        assertEquals(1.0, r.determinant(), 1e-12);
        r = new AxisRemap(new double[][]{{0, -1, 0}, {-1, 0, 0}, {0, 0, -1}});
        assertEquals(1.0, r.determinant(), 1e-12);
    }

    @Test public void thePhonesAxesLandOnTheModelsAxes() {
        double[] v = AxisRemap.PHONE.apply(1, 0, 0);   // phone x (right of the screen)
        assertArrayEquals(new double[]{0, -1, 0}, v, 1e-12);   // across the wrist, negative
        v = AxisRemap.PHONE.apply(0, 1, 0);            // phone y (top edge, toward the fingers)
        assertArrayEquals(new double[]{1, 0, 0}, v, 1e-12);    // along the arm
        v = AxisRemap.PHONE.apply(0, 0, 1);            // out of the screen
        assertArrayEquals(new double[]{0, 0, 1}, v, 1e-12);    // out of the sensor face
    }

    @Test public void aRotationKeepsTheSizeOfGravity() {
        double[] v = AxisRemap.PHONE.apply(0.3, -0.5, 0.8124038);
        assertEquals(Math.sqrt(0.09 + 0.25 + 0.66), Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]), 1e-5);
    }

    // ---- the server's orientation rule ----

    @Test public void theServersRuleCallsAlongArmAboveZeroTurnedRound() {
        assertTrue(OrientationCheck.turnedRound(0.01));
        assertFalse(OrientationCheck.turnedRound(0.0));
        assertFalse(OrientationCheck.turnedRound(-0.4));
    }

    @Test public void anArmHangingWithFingersDownReadsNotTurned() {
        OrientationCheck.Pose hanging = new OrientationCheck.Pose();
        for (int i = 0; i < 100; i++) hanging.add(0.02, -0.98, 0.05);   // top edge down: phone y reads -1 g
        assertEquals(-0.98, hanging.modelMean(AxisRemap.PHONE)[0], 1e-9);
        assertFalse(hanging.serverSaysTurned(AxisRemap.PHONE));
        assertEquals(100, hanging.samples());
    }

    @Test public void aLevelHandDecidesOnNoise() {
        OrientationCheck.Pose a = new OrientationCheck.Pose(), b = new OrientationCheck.Pose();
        a.add(0, 0.004, 1);
        b.add(0, -0.004, 1);
        assertTrue(a.serverSaysTurned(AxisRemap.PHONE));
        assertFalse(b.serverSaysTurned(AxisRemap.PHONE));
        assertNotNull(a.phoneMean());
    }

    // ---- rate meter ----

    @Test public void theRateMeterReportsTheAchievedRateAndChunksInTheLastHour() {
        RateMeter m = new RateMeter();
        for (int i = 0; i < 1000; i++) m.sample(i * 11_111_111L);   // about 90 Hz
        assertEquals(90.0, m.achievedHz(), 0.1);
        assertFalse(RateMeter.isLow(m.achievedHz()));
        assertTrue(RateMeter.isLow(80));
        m.restart();
        assertEquals(0, m.achievedHz(), 0);
        m.chunk(1_000);
        m.chunk(2_000);
        m.chunk(3_700_000);
        assertEquals(1, m.chunksInLastHour(3_700_000 + 1000));
        assertEquals(1, m.chunksInLastHour(3_700_000 + 3_000_000));
    }

    // ---- the demo's numbers ----

    private static MovementMetrics.Result last(double hz, double amplitudeG, int seconds) {
        MovementMetrics m = new MovementMetrics();
        MovementMetrics.Result r = null;
        for (int i = 0; i < seconds * 100; i++) {
            double t = i * 10.0;
            double a = amplitudeG * Math.sin(2 * Math.PI * hz * t / 1000.0);
            MovementMetrics.Result x = m.add(T0 + t, a, 0, 1.0);
            if (x != null) r = x;
        }
        return r;
    }

    @Test public void aSixHertzTremorIsHighBandAndATwoHertzSwingIsLowBand() {
        MovementMetrics.Result tremor = last(6, 0.1, 12), swing = last(2, 0.1, 12);
        assertNotNull(tremor);
        assertNotNull(swing);
        assertTrue(tremor.highPower > 10 * tremor.lowPower);
        assertTrue(swing.lowPower > 10 * swing.highPower);
        assertTrue(tremor.ratio < 0.1);
        assertTrue(swing.ratio > 10);
        assertTrue(tremor.entropy < 0.5);
    }

    @Test public void aStillPhoneReadsNearZero() {
        MovementMetrics.Result r = last(5, 0.0, 12);
        assertNotNull(r);
        assertTrue(r.index < 1);
        assertTrue(r.jerkRms < 0.01);
        assertTrue(Double.isNaN(r.ratio));
    }

    @Test public void jerkAndTheIndexGrowWithMovement() {
        MovementMetrics.Result small = last(6, 0.02, 12), big = last(6, 0.2, 12);
        assertTrue(big.jerkRms > 5 * small.jerkRms);
        assertTrue(big.index > 5 * small.index);
        assertTrue(big.index <= 100);
    }

    @Test public void theDemoNumbersWaitForTheFiltersAndDoNotBridgeGaps() {
        MovementMetrics m = new MovementMetrics();
        int results = 0;
        for (int i = 0; i < 500; i++) if (m.add(T0 + i * 10.0, 0.1 * Math.sin(i), 0, 1) != null) results++;
        assertEquals("not before 6 s", 0, results);
        m.add(T0 + 5000 + 500, 0, 0, 1);   // a 500 ms gap empties the window
        assertNull(m.add(T0 + 5510, 0, 0, 1));
    }

    @Test public void gyroIsHeldAtTheLatestReading() {
        MovementMetrics m = new MovementMetrics();
        m.setGyro(3, 4, 0);   // magnitude 5 rad/s
        MovementMetrics.Result r = null;
        for (int i = 0; i < 1200; i++) {
            MovementMetrics.Result x = m.add(T0 + i * 10.0, 0, 0, 1);
            if (x != null) r = x;
        }
        assertNotNull(r);
        assertEquals(5.0, r.gyroRms, 1e-9);
    }

    private static byte[] gunzip(byte[] in) throws Exception {
        try (InputStream gz = new GZIPInputStream(new ByteArrayInputStream(in))) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = gz.read(buf)) != -1) out.write(buf, 0, n);
            return out.toByteArray();
        }
    }
}
