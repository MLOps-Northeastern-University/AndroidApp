package com.careloop.patient.core.model;

import com.careloop.patient.core.json.Js;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.Instant;

/** Bodies for endpoint 16 (model status) and endpoint 17 (predictions). */
public final class ModelBodies {
    private ModelBodies() {}

    public static final String DOWNLOADED = "downloaded";
    public static final String ACTIVE = "active";
    public static final String FAILED = "failed";
    public static final String UNSUPPORTED = "unsupported";
    public static final String ROLLED_BACK = "rolled_back";

    public static final int MAX_PREDICTIONS_PER_CALL = 500;

    public static JSONObject status(String modelId, String status, String reason, String previousModelId,
                                    String appVersion, Instant at) throws JSONException {
        JSONObject o = new JSONObject();
        o.put("model_id", modelId);
        o.put("status", status);
        Js.putNullable(o, "reason", reason);
        Js.putNullable(o, "previous_model_id", previousModelId);
        o.put("app_version", appVersion);
        o.put("at", Js.iso(at));
        return o;
    }

    public static JSONObject prediction(String clientId, String modelId, String packId, Instant madeAt, float[] inputs,
                                        float[] output, boolean nudged, long latencyMs) throws JSONException {
        return prediction(clientId, modelId, packId, madeAt, null, inputs, output, nudged, latencyMs);
    }

    /**
     * As above, with hour_start: the UTC hour the model scored (on the hour), or null when it scored a rolling
     * window. The Backend matches it with that hour's check-in.
     */
    public static JSONObject prediction(String clientId, String modelId, String packId, Instant madeAt,
                                        Instant hourStart, float[] inputs, float[] output, boolean nudged,
                                        long latencyMs) throws JSONException {
        JSONObject o = new JSONObject();
        o.put("client_id", clientId);
        o.put("model_id", modelId);
        o.put("pack_id", packId);
        o.put("made_at", Js.iso(madeAt));
        if (hourStart != null) o.put("hour_start", Js.iso(hourStart));
        o.put("inputs", numbers(inputs));
        o.put("output", numbers(output));
        o.put("nudged", nudged);
        o.put("latency_ms", latencyMs);
        return o;
    }

    /** Floats as JSON numbers, rounded to 4 decimals so 0.71f is sent as 0.71 and not 0.70999998. */
    static JSONArray numbers(float[] v) throws JSONException {
        JSONArray a = new JSONArray();
        for (float f : v) {
            double d = Math.round((double) f * 10000.0) / 10000.0;
            if (d == Math.rint(d) && Math.abs(d) < 1e12) a.put((long) d); else a.put(d);
        }
        return a;
    }
}
