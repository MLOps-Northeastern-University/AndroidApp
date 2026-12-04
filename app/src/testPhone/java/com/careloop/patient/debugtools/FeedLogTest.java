package com.careloop.patient.debugtools;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The live feed's ring of events, the sync's answers on them, today's counters, and how states read. */
public class FeedLogTest {
    private static final LocalDate DAY = LocalDate.of(2026, 12, 4);

    private static FeedLog.Event chunk(String id) {
        return FeedLog.chunk(1000, id, 0, 600_000, 30_000, 120_000, 50);   // 30,000 samples at 50 Hz: 10 minutes
    }

    @Test public void theRingKeepsTheNewestAndShowsThemFirst() {
        FeedLog f = new FeedLog();
        for (int i = 0; i < FeedLog.MAX + 25; i++) f.add(FeedLog.info(i, "event " + i), DAY);
        assertEquals(FeedLog.MAX, f.size());
        List<FeedLog.Event> shown = f.newestFirst();
        assertEquals("event " + (FeedLog.MAX + 24), shown.get(0).label);
        assertEquals("event 25", shown.get(shown.size() - 1).label);   // the 25 oldest went
        assertTrue(shown.get(0).seq > shown.get(1).seq);
    }

    @Test public void theSyncsAnswerChangesTheItemsStateAndTheCounts() {
        FeedLog f = new FeedLog();
        f.add(chunk("c1"), DAY);
        f.add(chunk("c2"), DAY);
        f.add(FeedLog.dose(2000, "d1", "L-Dopa 100 mg"), DAY);
        f.add(FeedLog.checkIn(3000, 0, "r1", "kinesia: Good"), DAY);
        f.add(FeedLog.dose(4000, null, "Amantadine: no medicine matches"), DAY);   // skipped: not counted
        FeedLog.Counters c = f.counters(DAY);
        assertEquals(2, c.chunks);
        assertEquals(0, c.chunksSent);
        assertEquals(1, c.doses);
        assertEquals(1, c.checkIns);
        assertEquals(0, c.lastSentMs);

        assertTrue(f.outcome("c1", FeedLog.RETRY, "HTTP 503", 5000, DAY));
        assertTrue(f.outcome("c1", FeedLog.RETRY, "HTTP 503", 6000, DAY));
        FeedLog.Event c1 = byId(f, "c1");
        assertEquals(FeedLog.RETRY, c1.state);
        assertEquals(2, c1.tries);
        assertEquals(0, f.counters(DAY).lastSentMs);   // nothing went through yet

        assertTrue(f.outcome("c1", FeedLog.SENT, null, 7000, DAY));
        assertTrue(f.outcome("c1", FeedLog.SENT, null, 7500, DAY));   // told twice: counted once
        assertTrue(f.outcome("d1", FeedLog.REJECTED, "VALIDATION", 8000, DAY));
        c = f.counters(DAY);
        assertEquals(1, c.chunksSent);
        assertEquals(10.0, c.minutesSent, 1e-9);
        assertEquals(7500, c.lastSentMs);
        assertEquals(FeedLog.REJECTED, byId(f, "d1").state);
        assertEquals("VALIDATION", byId(f, "d1").code);
        assertEquals(FeedLog.WAITING, byId(f, "c2").state);
    }

    @Test public void anotherItemSentMovesLastSentButNoEvent() {
        FeedLog f = new FeedLog();
        f.add(chunk("c1"), DAY);
        assertFalse(f.outcome("reading-9", FeedLog.SENT, null, 9000, DAY));
        assertEquals(9000, f.counters(DAY).lastSentMs);
        assertEquals(FeedLog.WAITING, byId(f, "c1").state);
    }

    @Test public void theCountersStartAgainEachDay() {
        FeedLog f = new FeedLog();
        f.add(chunk("c1"), DAY);
        f.outcome("c1", FeedLog.SENT, null, 100, DAY);
        assertEquals(1, f.counters(DAY).chunks);
        assertEquals(0, f.counters(DAY.plusDays(1)).chunks);   // nothing today yet
        f.add(chunk("c2"), DAY.plusDays(1));
        FeedLog.Counters c = f.counters(DAY.plusDays(1));
        assertEquals(1, c.chunks);
        assertEquals(0, c.chunksSent);
        assertEquals(100, c.lastSentMs);   // last sent is not a daily count
        assertEquals(2, f.size());         // the events stay
    }

    @Test public void itSurvivesASaveAndALoad() throws Exception {
        FeedLog f = new FeedLog();
        f.add(chunk("c1"), DAY);
        f.add(FeedLog.checkIn(3000, 0, null, "kinesia: Asleep"), DAY);
        f.add(FeedLog.info(4000, "Replay of COPS-41 started"), DAY);
        f.outcome("c1", FeedLog.DROPPED, "HTTP 413", 5000, DAY);
        FeedLog g = FeedLog.fromJson(f.toJson());
        assertEquals(3, g.size());
        FeedLog.Event c1 = byId(g, "c1");
        assertEquals(FeedLog.DROPPED, c1.state);
        assertEquals("HTTP 413", c1.code);
        assertEquals(30_000, c1.samples);
        assertEquals(10.0, c1.minutes, 1e-9);
        FeedLog.Event skipped = g.newestFirst().get(1);
        assertNull(skipped.clientId);
        assertEquals(FeedLog.SKIPPED, skipped.state);
        assertEquals(1, g.counters(DAY).chunks);
        g.add(FeedLog.info(6000, "next"), DAY);
        assertTrue(g.newestFirst().get(0).seq > g.newestFirst().get(1).seq);   // numbering goes on
    }

    @Test public void statesReadAsTheSyncSaidThem() {
        FeedLog.Event e = chunk("c1");
        assertEquals("Waiting", FeedLog.stateText(e, true));
        assertEquals(FeedLog.TONE_WAIT, FeedLog.tone(e, true));
        assertEquals("Left the outbox", FeedLog.stateText(e, false));   // never claimed as sent
        e.state = FeedLog.SENT;
        assertEquals("Accepted", FeedLog.stateText(e, false));
        assertEquals(FeedLog.TONE_GOOD, FeedLog.tone(e, false));
        e.state = FeedLog.RETRY;
        e.tries = 3;
        assertEquals("Retrying (3)", FeedLog.stateText(e, true));
        e.state = FeedLog.REJECTED;
        e.code = "VALIDATION";
        assertEquals("Rejected: VALIDATION", FeedLog.stateText(e, false));
        assertEquals(FeedLog.TONE_BAD, FeedLog.tone(e, false));
        e.state = FeedLog.KEPT;
        assertEquals(FeedLog.TONE_WARN, FeedLog.tone(e, true));
    }

    @Test public void theOutboxLineNamesWhatWaits() {
        Map<String, Integer> counts = new HashMap<>();
        counts.put("reading", 0);
        counts.put("watch_chunk", 0);
        assertEquals("Outbox: empty, everything is sent", FeedLog.outboxLine(counts));
        counts.put("watch_chunk", 2);
        counts.put("dose", 1);
        counts.put("reading", 3);
        assertEquals("Outbox: 2 chunks, 1 dose, 3 other items waiting", FeedLog.outboxLine(counts));
    }

    private static FeedLog.Event byId(FeedLog f, String id) {
        for (FeedLog.Event e : f.newestFirst()) if (id.equals(e.clientId)) return e;
        throw new AssertionError("no event " + id);
    }
}
