package com.careloop.patient.core.sync;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class OutboxTest {
    @Test public void contractLimitsAndOrder() {
        assertEquals(Arrays.asList("reading", "prediction", "response", "dose", "request", "message", "watch_chunk"),
                Outbox.SEND_ORDER);   // what the patient writes goes before the big watch chunks
        assertEquals(1, Outbox.maxPerCall(Outbox.WATCH));
        assertEquals(500, Outbox.maxPerCall(Outbox.READING));
        assertEquals(500, Outbox.maxPerCall(Outbox.PREDICTION));
        assertEquals(1, Outbox.maxPerCall(Outbox.RESPONSE));   // the Backend takes one response per call
        assertEquals(200, Outbox.maxPerCall(Outbox.DOSE));
        assertEquals(1, Outbox.maxPerCall(Outbox.REQUEST));
        assertEquals(1, Outbox.maxPerCall(Outbox.MESSAGE));
        assertEquals("readings", Outbox.bodyKey(Outbox.READING));
    }

    @Test public void batchesAndHalves() {
        List<Integer> items = new ArrayList<>();
        for (int i = 0; i < 1201; i++) items.add(i);
        List<List<Integer>> b = Outbox.batches(items, 500);
        assertEquals(3, b.size());
        assertEquals(500, b.get(0).size());
        assertEquals(201, b.get(2).size());
        List<List<Integer>> h = Outbox.halves(b.get(2));
        assertEquals(100, h.get(0).size());
        assertEquals(101, h.get(1).size());
        assertEquals(1, Outbox.halves(Arrays.asList(7)).size());
    }

    @Test public void outcomesFromTheErrorTable() {
        assertEquals(CallOutcome.OK, CallOutcome.of(200, null));
        assertEquals(CallOutcome.OK, CallOutcome.of(204, null));
        assertEquals(CallOutcome.OK, CallOutcome.of(304, null));
        assertEquals(CallOutcome.RETRY, CallOutcome.of(0, null));
        assertEquals(CallOutcome.RETRY, CallOutcome.of(500, "SERVER_ERROR"));
        assertEquals(CallOutcome.RETRY, CallOutcome.of(503, null));
        assertEquals(CallOutcome.WAIT, CallOutcome.of(429, "RATE_LIMITED"));
        assertEquals(CallOutcome.SPLIT, CallOutcome.of(413, "BATCH_TOO_LARGE"));
        assertEquals(CallOutcome.DROP, CallOutcome.of(400, "BAD_JSON"));
        assertEquals(CallOutcome.DROP, CallOutcome.of(422, "VALIDATION_FAILED"));
        assertEquals(CallOutcome.DROP, CallOutcome.of(404, "NOT_FOUND"));
        assertEquals(CallOutcome.ENROLL_AGAIN, CallOutcome.of(401, "UNAUTHORIZED"));
        assertEquals(CallOutcome.ENDED, CallOutcome.of(401, "ENROLLMENT_ENDED"));
    }

    @Test public void aRedirectKeepsTheOutbox() {
        assertEquals(CallOutcome.RETRY, CallOutcome.of(301, null));
        assertEquals(CallOutcome.RETRY, CallOutcome.of(302, null));   // a captive portal
        assertEquals(CallOutcome.RETRY, CallOutcome.of(307, null));
        assertEquals(CallOutcome.RETRY, CallOutcome.of(101, null));
        assertEquals(CallOutcome.DROP, CallOutcome.of(418, null));    // any 4xx still says the call is wrong
    }

    @Test public void eachFailureHalvesTheBatchDownToOne() {
        assertEquals(500, Outbox.batchSize(Outbox.READING, 0));
        assertEquals(250, Outbox.batchSize(Outbox.READING, 1));
        assertEquals(1, Outbox.batchSize(Outbox.READING, 9));
        assertEquals(1, Outbox.batchSize(Outbox.READING, 200));
        assertEquals(1, Outbox.batchSize(Outbox.REQUEST, 0));
        assertEquals(200, Outbox.batchSize(Outbox.DOSE, -1));
    }
}
