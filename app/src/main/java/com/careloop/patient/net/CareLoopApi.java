package com.careloop.patient.net;

import android.net.Uri;

import com.careloop.patient.core.api.ApiError;
import com.careloop.patient.core.api.Bodies;
import com.careloop.patient.core.api.PatientRequest;
import com.careloop.patient.core.api.UploadResult;
import com.careloop.patient.core.api.Uploads;
import com.careloop.patient.core.plan.BackendPlan;
import com.careloop.patient.core.sync.Outbox;
import com.careloop.patient.core.watch.WatchUpload;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * The 17 calls of the Mednova Android contract, version 1, in the Backend's shapes where it had the call first
 * (enroll, care plan, push token, responses, doses) and in the contract's shapes for the others, which the Backend
 * added later as they are. Every call sends
 * the contract headers. Errors come back as ApiException with the status and a contract code (mapped from the
 * Backend's messages by ApiError); the caller decides what to do with core.sync.CallOutcome. Nothing here logs a
 * body.
 */
public final class CareLoopApi {
    /** Makes a new ID token after a 401, for a token that ran out. */
    public interface TokenRefresher { String refreshed(); }

    private final Transport transport;
    private final String appVersion;
    private volatile TokenRefresher refresher;

    public CareLoopApi(Transport transport, String appVersion) {
        this.transport = transport;
        this.appVersion = appVersion;
    }

    public String appVersion() { return appVersion; }

    public void setTokenRefresher(TokenRefresher r) { refresher = r; }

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

    // 1. With the ID token of the Firebase sign-in (PatientAuth.signIn) that the code links to the patient.
    public Bodies.EnrollResult enroll(String idToken, String code) throws ApiException {
        try {
            return Bodies.EnrollResult.parse(json(call("POST", "/v1/enroll", idToken, Bodies.enroll(code), null)));
        } catch (JSONException e) {
            throw bad();
        }
    }

    // 2. The Backend's answer comes back in the app's care plan shape (BackendPlan).
    public Fetched getCarePlan(String token, String etag) throws ApiException {
        Transport.Response r = call("GET", "/v1/me/care-plan", token, null, etag);
        if (r.status == 304) return new Fetched(null, etag);
        JSONObject body = json(r);
        if (BackendPlan.isBackendShape(body)) {
            try {
                body = BackendPlan.toAppShape(body, ZoneId.systemDefault(), Instant.now());
            } catch (JSONException e) {
                throw bad();
            }
        }
        return new Fetched(body, r.header("ETag"));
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

    // 5, 6, 7, 17. Items the Backend does not store (missed doses: the absence of one) are not sent; with nothing left,
    // there is no call, and every item counts as accepted.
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
            JSONObject body = Uploads.body(outboxType, items);
            if (body == null) return new UploadResult(items.length(), Collections.<UploadResult.Rejection>emptyList());
            return UploadResult.parse(json(call("POST", path, token, body, null)));
        } catch (JSONException e) {
            throw bad();
        }
    }

    // Not in the contract (the Backend has it): one wrist movement chunk (core/watch/WatchUpload has the shape).
    public UploadResult uploadWatchChunk(String token, JSONObject body) throws ApiException {
        return UploadResult.parse(json(call("POST", WatchUpload.PATH, token, body, null)));
    }

    // 8
    public JSONObject getMessages(String token, String after) throws ApiException {
        String path = after == null ? "/v1/me/messages" : "/v1/me/messages?after=" + Uri.encode(after);
        return json(call("GET", path, token, null, null));
    }

    // The patient writes to the care team (POST /v1/me/messages). Returns the message as the server keeps it.
    public JSONObject postMessage(String token, JSONObject body) throws ApiException {
        return json(call("POST", "/v1/me/messages", token, body, null));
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
        Transport.Response r = send(method, path, token, body, etag);
        TokenRefresher refresh = refresher;
        if (r.status == 401 && token != null && refresh != null) {
            // An ID token lasts an hour. One that ran out during a sync is not a sign-out: try once with a new one.
            String fresh = refresh.refreshed();
            if (fresh != null && !fresh.equals(token)) r = send(method, path, fresh, body, etag);
        }
        if (r.status >= 200 && r.status < 300 || r.status == 304) return r;
        String code = null;
        try {
            ApiError err = ApiError.parse(new JSONObject(new String(r.body, StandardCharsets.UTF_8)));
            code = err.code;
        } catch (JSONException ignored) {
            // Not an error body we know (a proxy page, a cold start). The status is enough.
        }
        throw new ApiException(r.status, code, "HTTP " + r.status, retryAfter(r));
    }

    private Transport.Response send(String method, String path, String token, JSONObject body, String etag)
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
        try {
            return transport.send(new Transport.Request(method, path, h, bytes));
        } catch (IOException e) {
            throw new ApiException(ApiException.NO_RESPONSE, null, "no response", -1);
        }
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
