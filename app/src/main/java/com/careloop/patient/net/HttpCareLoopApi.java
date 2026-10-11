package com.careloop.patient.net;

import com.careloop.patient.core.AdherenceRules;
import com.careloop.patient.core.DailySummary;
import com.careloop.patient.core.Finding;
import com.careloop.patient.core.SummaryJson;
import com.careloop.patient.data.CarePlan;
import com.careloop.patient.data.RecoveryRepository;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/** The only class in the app that touches the network. Implements the JSON contract in the README. */
public final class HttpCareLoopApi implements CareLoopApi {
    private final String baseUrl;

    public HttpCareLoopApi(String baseUrl) {
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
    }

    private String enrollmentPath(String enrollmentId, String suffix) {
        return "/v1/enrollments/" + enrollmentId + suffix;
    }

    @Override
    public EnrollResult enroll(String code) throws ApiException {
        try {
            JSONObject body = new JSONObject().put("code", code);
            JSONObject resp = post("/v1/enroll", body, null);
            CarePlan plan = CarePlan.fromEnrollJson(resp);
            return new EnrollResult(plan.enrollmentId, plan.token, plan);
        } catch (JSONException e) {
            throw new ApiException(ApiException.BAD_RESPONSE, String.valueOf(e.getMessage()));
        }
    }

    @Override
    public void uploadSummaries(String enrollmentId, String token, List<DailySummary> summaries) throws ApiException {
        try {
            JSONArray arr = new JSONArray();
            for (DailySummary s : summaries) arr.put(SummaryJson.toJson(s));
            post(enrollmentPath(enrollmentId, "/daily-summaries"), new JSONObject().put("summaries", arr), token);
        } catch (JSONException e) {
            throw new ApiException(ApiException.BAD_RESPONSE, String.valueOf(e.getMessage()));
        }
    }

    @Override
    public void uploadFindings(String enrollmentId, String token, List<Finding> findings) throws ApiException {
        try {
            JSONArray arr = new JSONArray();
            for (Finding f : findings) {
                JSONObject o = new JSONObject();
                o.put("date", f.date.toString());
                o.put("code", f.code);
                o.put("severity", f.severity);
                o.put("value", f.value);
                o.put("detail", f.detail);
                arr.put(o);
            }
            post(enrollmentPath(enrollmentId, "/findings"), new JSONObject().put("findings", arr), token);
        } catch (JSONException e) {
            throw new ApiException(ApiException.BAD_RESPONSE, String.valueOf(e.getMessage()));
        }
    }

    @Override
    public void uploadCheckIn(String enrollmentId, String token, long createdAtMs,
                              Map<String, Integer> answers, String mode, int outcome) throws ApiException {
        try {
            JSONObject a = new JSONObject();
            for (Map.Entry<String, Integer> e : answers.entrySet()) a.put(e.getKey(), e.getValue().intValue());
            JSONObject body = new JSONObject();
            body.put("createdAt", Instant.ofEpochMilli(createdAtMs).toString());
            body.put("answers", a);
            body.put("mode", mode);
            body.put("outcome", outcome);
            post(enrollmentPath(enrollmentId, "/check-ins"), body, token);
        } catch (JSONException e) {
            throw new ApiException(ApiException.BAD_RESPONSE, String.valueOf(e.getMessage()));
        }
    }

    @Override
    public void uploadDoses(String enrollmentId, String token, List<RecoveryRepository.PendingDose> doses)
            throws ApiException {
        try {
            JSONArray arr = new JSONArray();
            for (RecoveryRepository.PendingDose d : doses) {
                JSONObject o = new JSONObject();
                o.put("doseId", d.doseId);
                o.put("date", d.date);
                o.put("slot", d.slot);
                o.put("name", d.name);
                o.put("status", d.status == AdherenceRules.TAKEN ? "TAKEN" : "UNMARKED");
                o.put("at", Instant.ofEpochMilli(d.atMs).toString());
                arr.put(o);
            }
            post(enrollmentPath(enrollmentId, "/doses"), new JSONObject().put("doses", arr), token);
        } catch (JSONException e) {
            throw new ApiException(ApiException.BAD_RESPONSE, String.valueOf(e.getMessage()));
        }
    }

    @Override
    public String fetchReviewedAt(String enrollmentId, String token) throws ApiException {
        JSONObject resp = get(enrollmentPath(enrollmentId, "/status"), token);
        return resp.isNull("reviewedAt") ? null : resp.optString("reviewedAt", null);
    }

    @Override
    public void closeEnrollment(String enrollmentId, String token, String reason) throws ApiException {
        try {
            post(enrollmentPath(enrollmentId, "/close"), new JSONObject().put("reason", reason), token);
        } catch (JSONException e) {
            throw new ApiException(ApiException.BAD_RESPONSE, String.valueOf(e.getMessage()));
        }
    }

    private JSONObject post(String path, JSONObject body, String token) throws ApiException {
        HttpURLConnection c = null;
        try {
            URL url = new URL(baseUrl + path);
            c = (HttpURLConnection) url.openConnection();
            c.setConnectTimeout(15000);
            c.setReadTimeout(15000);
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            c.setRequestProperty("Accept", "application/json");
            if (token != null) c.setRequestProperty("Authorization", "Bearer " + token);
            byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);
            c.setFixedLengthStreamingMode(bytes.length);
            try (OutputStream os = c.getOutputStream()) { os.write(bytes); }
            int status = c.getResponseCode();
            InputStream is = status >= 400 ? c.getErrorStream() : c.getInputStream();
            String text = is == null ? "" : readAll(is);
            if (status >= 400) throw new ApiException(status, "HTTP " + status);
            return text.isEmpty() ? new JSONObject() : new JSONObject(text);
        } catch (IOException e) {
            throw new ApiException(ApiException.NETWORK, String.valueOf(e.getMessage()));
        } catch (JSONException e) {
            throw new ApiException(ApiException.BAD_RESPONSE, String.valueOf(e.getMessage()));
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private JSONObject get(String path, String token) throws ApiException {
        HttpURLConnection c = null;
        try {
            URL url = new URL(baseUrl + path);
            c = (HttpURLConnection) url.openConnection();
            c.setConnectTimeout(15000);
            c.setReadTimeout(15000);
            c.setRequestMethod("GET");
            c.setRequestProperty("Accept", "application/json");
            if (token != null) c.setRequestProperty("Authorization", "Bearer " + token);
            int status = c.getResponseCode();
            InputStream is = status >= 400 ? c.getErrorStream() : c.getInputStream();
            String text = is == null ? "" : readAll(is);
            if (status >= 400) throw new ApiException(status, "HTTP " + status);
            return text.isEmpty() ? new JSONObject() : new JSONObject(text);
        } catch (IOException e) {
            throw new ApiException(ApiException.NETWORK, String.valueOf(e.getMessage()));
        } catch (JSONException e) {
            throw new ApiException(ApiException.BAD_RESPONSE, String.valueOf(e.getMessage()));
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private static String readAll(InputStream is) throws IOException {
        try (InputStream in = is) {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) != -1) bos.write(buf, 0, n);
            return new String(bos.toByteArray(), StandardCharsets.UTF_8);
        }
    }
}
