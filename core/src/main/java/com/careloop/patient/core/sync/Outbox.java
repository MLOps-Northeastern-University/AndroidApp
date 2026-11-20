package com.careloop.patient.core.sync;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * What the outbox may hold, the order the sync sends it in, and how many items go in one call.
 * Requests and check-in responses go one per call, because endpoints 9 and 6 take a single body.
 */
public final class Outbox {
    private Outbox() {}

    public static final String READING = "reading";
    public static final String PREDICTION = "prediction";
    public static final String RESPONSE = "response";
    public static final String DOSE = "dose";
    public static final String REQUEST = "request";
    public static final String WATCH = "watch_chunk";   // wrist movement from the watch; the samples are in a file
    public static final String MESSAGE = "message";     // the patient writing to the care team

    /**
     * The contract's send order: readings, predictions, answers, doses, requests. Watch chunks go last: they are
     * the biggest, and a request (perhaps an urgent one) must not wait behind them.
     */
    public static final List<String> SEND_ORDER = Collections.unmodifiableList(
            Arrays.asList(READING, PREDICTION, RESPONSE, DOSE, REQUEST, MESSAGE, WATCH));

    public static int maxPerCall(String type) {
        switch (type) {
            case READING: return 500;
            case PREDICTION: return 500;
            case RESPONSE: return 1;   // the Backend takes one condition's answers per call
            case DOSE: return 200;
            case REQUEST: return 1;
            case MESSAGE: return 1;   // POST /v1/me/messages takes one
            case WATCH: return 1;
            default: throw new IllegalArgumentException("unknown outbox type " + type);
        }
    }

    /**
     * How many to send in one call when the oldest waiting item has failed {@code tries} times: the contract's
     * limit, halved for each failure. An item the server keeps failing (a 5xx on that item alone) ends up sent
     * by itself, so it can no longer hold back the items sent with it.
     */
    public static int batchSize(String type, int tries) {
        return Math.max(1, maxPerCall(type) >> Math.min(Math.max(tries, 0), 30));
    }

    /** The key that wraps a batch in the request body, for example {"readings": [...]}. */
    public static String bodyKey(String type) {
        switch (type) {
            case READING: return "readings";
            case PREDICTION: return "predictions";
            case DOSE: return "doses";
            default: throw new IllegalArgumentException("not a batched type " + type);
        }
    }

    /** Splits items into calls of at most {@code max}. */
    public static <T> List<List<T>> batches(List<T> items, int max) {
        if (max < 1) throw new IllegalArgumentException("max < 1");
        List<List<T>> out = new ArrayList<>();
        for (int i = 0; i < items.size(); i += max) out.add(new ArrayList<>(items.subList(i, Math.min(items.size(), i + max))));
        return out;
    }

    /** After a 413, split the batch in two and send each half again. */
    public static <T> List<List<T>> halves(List<T> batch) {
        if (batch.size() < 2) return Collections.singletonList(batch);
        int mid = batch.size() / 2;
        return Arrays.asList(new ArrayList<>(batch.subList(0, mid)), new ArrayList<>(batch.subList(mid, batch.size())));
    }
}
