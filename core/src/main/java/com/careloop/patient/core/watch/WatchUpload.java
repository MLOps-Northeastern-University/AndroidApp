package com.careloop.patient.core.watch;

import com.careloop.patient.core.json.Js;

import org.json.JSONException;
import org.json.JSONObject;

import java.time.Instant;
import java.util.Base64;

/**
 * One wrist movement chunk on its way to the API: POST /v1/me/watch-chunks, one chunk per call. The Backend does
 * not have this call yet; this is the shape the app asks for. The outbox keeps only {@link #describe}'s small
 * description (sealed) and the name of the sealed file with the samples; the samples go in the call as base64.
 */
public final class WatchUpload {
    public static final String PATH = "/v1/me/watch-chunks";

    private WatchUpload() {}

    /** The outbox item for a chunk saved in {@code file}: everything but the samples. */
    public static JSONObject describe(AccelChunk c, byte[] encoded, String file, String wrist, int wornMinutes)
            throws JSONException {
        return new JSONObject()
                .put("client_id", c.clientId())
                .put("file", file)
                .put("start", Js.iso(Instant.ofEpochMilli(c.startMs)))
                .put("end", Js.iso(Instant.ofEpochMilli(c.endMs())))
                .put("start_ms", c.startMs)
                .put("rate_hz", c.rateHz)
                .put("units", WatchConfig.UNITS)
                .put("counts_per_g", c.countsPerG)
                .put("samples", c.samples())
                .put("wrist", wrist)
                .put("worn_minutes", wornMinutes)
                .put("format", "CLA1+gzip")
                .put("sha256", AccelChunk.sha256(encoded));
    }

    /** The body of the call: the description, without the phone's file name, and the chunk as base64. */
    public static JSONObject body(JSONObject description, byte[] encoded) throws JSONException {
        if (!AccelChunk.sha256(encoded).equals(Js.str(description, "sha256"))) {
            throw new IllegalArgumentException("chunk file does not match its description");
        }
        JSONObject o = new JSONObject(description.toString());
        o.remove("file");
        o.put("data", Base64.getEncoder().encodeToString(encoded));
        return o;
    }
}
