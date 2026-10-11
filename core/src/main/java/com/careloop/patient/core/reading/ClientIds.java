package com.careloop.patient.core.reading;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * Client ids for uploads. Device data gets a name-based id from what identifies it in Health Connect
 * (a record id, or a metric and bucket start), so re-reading the last 2 days gives the same ids and the
 * server stores each item once. Typed readings, answers, and requests get a random id when created.
 */
public final class ClientIds {
    private ClientIds() {}

    public static String random() { return UUID.randomUUID().toString(); }

    public static String forDevice(String metric, String key) {
        return UUID.nameUUIDFromBytes(("careloop:" + metric + ":" + key).getBytes(StandardCharsets.UTF_8)).toString();
    }
}
