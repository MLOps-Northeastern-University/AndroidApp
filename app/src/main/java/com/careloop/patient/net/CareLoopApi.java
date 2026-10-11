package com.careloop.patient.net;

import android.net.Uri;
import android.os.Build;

import com.careloop.patient.core.api.ApiError;
import com.careloop.patient.core.api.Bodies;
import com.careloop.patient.core.api.PatientRequest;
import com.careloop.patient.core.api.UploadResult;
import com.careloop.patient.core.sync.Outbox;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.Map;

/**
 * The 17 calls of the Mednova Android contract, version 1. Every call sends the contract headers. Errors come
 * back as ApiException with the status and the contract code; the caller decides what to do with
 * core.sync.CallOutcome. Nothing here logs a body.
 */
public final class CareLoopApi {
    private final Transport transport;
    private final String appVersion;

    public CareLoopApi(Transport transport, String appVersion) {
        this.transport = transport;
        this.appVersion = appVersion;
    }

    public String appVersion() { return appVersion; }

    /** A GET answered with ETag support. {@code body} is null on 304. */
    public static final class Fetched {
        public final JSONObject body;
        public final String etag;
        Fetched(JSONObject body, String etag) {
            this.body = body;
            this.etag = etag;
        }
        public boolean unchanged() { return body == null; }
    }

    // 1
    public Bodies.EnrollResult enroll(String code) throws ApiException {
        try {
            JSONObject body = Bodies.enroll(code, Build.VERSION.RELEASE, appVersion);
            return Bodies.EnrollResult.parse(json(call("POST", "/v1/enroll", null, body, null)));
        } catch (JSONException e) {
            throw bad();
        }
    }

    // 2
    public Fetched getCarePlan(String token, String etag) throws ApiException {
        Transport.Response r = call("GET", "/v1/me/care-plan", token, null, etag);
        return r.status == 304 ? new Fetched(null, etag) : new Fetched(json(r), r.header("ETag"));
    }

    // 3
    public JSONObject patchProfile(String token, JSONObject body) throws ApiException {
        return json(call("PATCH", "/v1/me/profile", token, body, null));
    }

    // 4
    public void postPushToken(String token, String fcmToken) throws ApiException {
        try {
            call("POST", "/v1/me/push-token", token, Bodies.pushToken(fcmToken), null);
        } catch (JSONException e) {
            throw bad();
        }
    }

    // 5, 6, 7, 17
    public UploadResult upload(String token, String outboxType, JSONArray items) throws ApiException {
        String path;
        switch (outboxType) {
            case Outbox.READING: path = "/v1/me/readings"; break;
            case Outbox.RESPONSE: path = "/v1/me/responses"; break;
            case Outbox.DOSE: path = "/v1/me/doses"; break;
            case Outbox.PREDICTION: path = "/v1/me/predictions"; break;
            default: throw new IllegalArgumentException("not an upload type");
        }
        try {
            JSONObject body = new JSONObject().put(Outbox.bodyKey(outboxType), items);
            return UploadResult.parse(json(call("POST", path, token, body, null)));
        } catch (JSONException e) {
            throw bad();
        }
    }

    // 8
    public JSONObject getMessages(String token, String after) throws ApiException {
        String path = after == null ? "/v1/me/messages" : "/v1/me/messages?after=" + Uri.encode(after);
        return json(call("GET", path, token, null, null));
    }

    // 9
    public PatientRequest postRequest(String token, JSONObject createBody) throws ApiException {
        JSONObject o = json(call("POST", "/v1/me/requests", token, createBody, null));
        PatientRequest p = PatientRequest.parse(o);
        if (p.requestId == null) throw bad();
        return p;
    }

    // 10
    public JSONObject getRequests(String token) throws ApiException {
        return json(call("GET", "/v1/me/requests", token, null, null));
    }

    // 11
    public JSONObject getLabs(String token) throws ApiException {
        return json(call("GET", "/v1/me/labs", token, null, null));
    }

    // 12
    public void downloadLabFile(String token, String labId, File out) throws ApiException {
        write(call("GET", "/v1/me/labs/" + Uri.encode(labId) + "/file", token, null, null), out);
    }

    // 13
    public void stopSharing(String token) throws ApiException {
        try {
            call("POST", "/v1/me/stop-sharing", token, Bodies.stopSharing(), null);
        } catch (JSONException e) {
            throw bad();
        }
    }

    // 14
    public Fetched getModels(String token, String etag) throws ApiException {
        Transport.Response r = call("GET", "/v1/me/models", token, null, etag);
        return r.status == 304 ? new Fetched(null, etag) : new Fetched(json(r), r.header("ETag"));
    }

    // 15. Returns the X-Model-SHA256 header, or null.
    public String downloadModelFile(String token, String filePath, File out) throws ApiException {
        if (filePath == null || !filePath.startsWith("/v1/me/models/")) throw bad();
        Transport.Response r = call("GET", filePath, token, null, null);
        write(r, out);
        return r.header("X-Model-SHA256");
    }

    // 16
    public void postModelStatus(String token, JSONObject body) throws ApiException {
        call("POST", "/v1/me/models/status", token, body, null);
    }

    // ---- plumbing ----

    private Transport.Response call(String method, String path, String token, JSONObject body, String etag)
            throws ApiException {
        Map<String, String> h = new HashMap<>();
        h.put("Accept", "application/json");
        h.put("X-App-Version", appVersion);
        h.put("X-Time-Zone", ZoneId.systemDefault().getId());
        if (token != null) h.put("Authorization", "Bearer " + token);
        if (etag != null) h.put("If-None-Match", etag);
        byte[] bytes = null;
        if (body != null) {
            h.put("Content-Type", "application/json");
            bytes = body.toString().getBytes(StandardCharsets.UTF_8);
        }
        Transport.Response r;
        try {
            r = transport.send(new Transport.Request(method, path, h, bytes));
        } catch (IOException e) {
            throw new ApiException(ApiException.NO_RESPONSE, null, "no response", -1);
        }
        if (r.status >= 200 && r.status < 300 || r.status == 304) return r;
        String code = null;
        try {
            ApiError err = ApiError.parse(new JSONObject(new String(r.body, StandardCharsets.UTF_8)));
            code = err.code;
        } catch (JSONException ignored) {
            // Not the contract shape (a proxy page, a cold start). The status is enough.
        }
        throw new ApiException(r.status, code, "HTTP " + r.status, retryAfter(r));
    }

    private static long retryAfter(Transport.Response r) {
        String v = r.header("Retry-After");
        if (v == null) return -1;
        try {
            return Math.max(0, Long.parseLong(v.trim()));
        } catch (NumberFormatException e) {
            return -1;   // the HTTP-date form is not used by our API
        }
    }

    private static JSONObject json(Transport.Response r) throws ApiException {
        if (r.body.length == 0) return new JSONObject();
        try {
            return new JSONObject(new String(r.body, StandardCharsets.UTF_8));
        } catch (JSONException e) {
            throw bad();
        }
    }

    private static void write(Transport.Response r, File out) throws ApiException {
        try (FileOutputStream os = new FileOutputStream(out)) {
            os.write(r.body);
            os.getFD().sync();
        } catch (IOException e) {
            out.delete();
            throw new ApiException(ApiException.NO_RESPONSE, null, "write failed", -1);
        }
    }

    private static ApiException bad() {
        return new ApiException(ApiException.BAD_RESPONSE, null, "bad response", -1);
    }
}
