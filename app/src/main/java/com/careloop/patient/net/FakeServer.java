package com.careloop.patient.net;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.pdf.PdfDocument;
import android.os.Handler;
import android.os.Looper;
import android.util.AtomicFile;
import android.util.Base64;

import com.careloop.patient.core.api.Bodies;
import com.careloop.patient.core.json.Js;
import com.careloop.patient.core.reading.ManualRanges;
import com.careloop.patient.core.reading.Metric;
import com.careloop.patient.core.sync.Outbox;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * An offline stand-in for the Mednova API, so the app can be built and demoed before the server exists. It
 * answers the same paths, status codes, headers, and JSON shapes as the contract, so CareLoopApi runs the same
 * code in both modes. State lives in one file in app storage. It counts uploads but does not keep the values.
 *
 * Demo code: DEMO-CARE (type 2 diabetes and hypertension). The code can be used again, for demos.
 */
public final class FakeServer implements Transport {
    public interface PushSink { void push(String type); }

    public static final String SIM_PRESCRIPTION = "prescription";
    public static final String SIM_APPOINTMENT = "appointment";
    public static final String SIM_MESSAGE = "message";
    public static final String SIM_CHECKIN = "checkin";
    public static final String SIM_LAB = "lab";
    public static final String SIM_END = "end";
    public static final String SIM_MODEL_NEW = "model_new";
    public static final String SIM_MODEL_ROLLBACK = "model_rollback";
    public static final String SIM_MODEL_BAD = "model_bad";

    private static final String MODEL_V1 = "diabetes-spike-v1";
    private static final String MODEL_V2 = "diabetes-spike-v2";
    private static final String MODEL_BAD = "diabetes-spike-v3";

    private static final String DEMO_CODE = "DEMO-CARE";
    private static final long FUTURE_SLACK_S = 10 * 60;
    private static final long REQUEST_ANSWER_AFTER_S = 120;
    private static final int MAX_SEEN_IDS = 5000;

    private final Context app;
    private final AtomicFile file;
    private final SecureRandom random = new SecureRandom();
    private final Handler main = new Handler(Looper.getMainLooper());
    private JSONObject state;
    private PushSink pushSink;
    private volatile boolean offline;
    private volatile boolean serverErrors;

    FakeServer(Context app) { this(app, "fake_server.json"); }

    /** Tests use their own state file, so they never touch the demo patient. */
    public FakeServer(Context app, String stateFile) {
        this.app = app;
        this.file = new AtomicFile(new java.io.File(app.getFilesDir(), stateFile));
    }

    public void setPushSink(PushSink sink) { this.pushSink = sink; }
    public void setOffline(boolean v) { offline = v; }
    public boolean isOffline() { return offline; }
    public void setServerErrors(boolean v) { serverErrors = v; }
    public boolean hasServerErrors() { return serverErrors; }

    // ---------------------------------------------------------------- transport

    @Override
    public synchronized Response send(Request r) throws IOException {
        if (offline) throw new IOException("offline (demo switch)");
        if (serverErrors) return error(503, "SERVER_ERROR", "Try again soon.");
        load();
        try {
            String path = r.path;
            String query = null;
            int q = path.indexOf('?');
            if (q >= 0) {
                query = path.substring(q + 1);
                path = path.substring(0, q);
            }
            if (r.method.equals("POST") && path.equals("/v1/enroll")) return enroll(body(r));
            if (!path.startsWith("/v1/me/")) return error(404, "NOT_FOUND", "No such path.");
            Response auth = checkAuth(r);
            if (auth != null) return auth;
            String key = r.method + " " + path;
            switch (key) {
                case "GET /v1/me/care-plan": return carePlan(r);
                case "PATCH /v1/me/profile": return profile(body(r));
                case "POST /v1/me/push-token": return pushToken(body(r));
                case "POST /v1/me/readings": return upload(Outbox.READING, body(r));
                case "POST /v1/me/predictions": return upload(Outbox.PREDICTION, body(r));
                case "POST /v1/me/responses": return upload(Outbox.RESPONSE, body(r));
                case "POST /v1/me/doses": return upload(Outbox.DOSE, body(r));
                case "GET /v1/me/messages": return messages(query);
                case "POST /v1/me/requests": return createRequest(body(r));
                case "GET /v1/me/requests": return requests();
                case "GET /v1/me/labs": return ok(new JSONObject().put("labs", patient().getJSONArray("labs")));
                case "POST /v1/me/stop-sharing": return stopSharing();
                case "GET /v1/me/models": return models(r);
                case "POST /v1/me/models/status": return modelStatus(body(r));
                default: break;
            }
            if (r.method.equals("GET") && path.startsWith("/v1/me/labs/") && path.endsWith("/file")) {
                return labFile(path.substring("/v1/me/labs/".length(), path.length() - "/file".length()));
            }
            if (r.method.equals("GET") && path.startsWith("/v1/me/models/") && path.endsWith("/file")) {
                return modelFile(path.substring("/v1/me/models/".length(), path.length() - "/file".length()));
            }
            return error(404, "NOT_FOUND", "No such path.");
        } catch (JSONException e) {
            return error(400, "BAD_JSON", "The body is not valid JSON.");
        }
    }

    private static JSONObject body(Request r) throws JSONException {
        if (r.body == null || r.body.length == 0) throw new JSONException("empty body");
        return new JSONObject(new String(r.body, StandardCharsets.UTF_8));
    }

    private Response checkAuth(Request r) throws JSONException {
        String h = r.header("Authorization");
        String token = h != null && h.startsWith("Bearer ") ? h.substring(7) : null;
        if (token == null) return error(401, "UNAUTHORIZED", "Sign in again.");
        String hash = hash(token);
        if (state.getJSONArray("ended_tokens").toString().contains("\"" + hash + "\"")) {
            return error(401, "ENROLLMENT_ENDED", "Monitoring has ended.");
        }
        if (!hash.equals(state.optString("token_hash")) || state.isNull("patient")) {
            return error(401, "UNAUTHORIZED", "Sign in again.");
        }
        return null;
    }

    // ---------------------------------------------------------------- endpoints

    private Response enroll(JSONObject body) throws JSONException {
        String code = Bodies.normalizeCode(Js.str(body, "code"));
        if (!DEMO_CODE.equals(code)) {
            return error(404, "INVALID_CODE", "Check the code on your discharge paper, or call the clinic.");
        }
        byte[] raw = new byte[32];
        random.nextBytes(raw);
        String token = Base64.encodeToString(raw, Base64.URL_SAFE | Base64.NO_PADDING | Base64.NO_WRAP);
        endCurrentPatient();
        state.put("token_hash", hash(token));
        state.put("patient", newPatient());
        save();
        return ok(new JSONObject().put("patient_token", token).put("care_plan", plan()));
    }

    private Response carePlan(Request r) throws JSONException {
        String etag = "\"" + plan().getInt("version") + "\"";
        if (etag.equals(r.header("If-None-Match"))) return new Response(304, Collections.singletonMap("ETag", etag), null);
        return new Response(200, Collections.singletonMap("ETag", etag), bytes(plan()));
    }

    private Response profile(JSONObject body) throws JSONException {
        Set<String> allowed = new HashSet<>(java.util.Arrays.asList("preferred_name", "phone", "email"));
        for (Iterator<String> it = body.keys(); it.hasNext(); ) {
            String k = it.next();
            if (!allowed.contains(k)) return error(422, "VALIDATION_FAILED", "Only preferred name, phone, and email can change.");
        }
        JSONObject p = plan().getJSONObject("patient");
        for (Iterator<String> it = body.keys(); it.hasNext(); ) {
            String k = it.next();
            Object v = body.get(k);
            if (v != JSONObject.NULL && v.toString().length() > 120) return error(422, "VALIDATION_FAILED", "Too long.");
            p.put(k, v);
        }
        bumpPlan();
        save();
        return ok(new JSONObject().put("patient", p).put("version", plan().getInt("version")));
    }

    private Response pushToken(JSONObject body) throws JSONException {
        if (Js.str(body, "fcm_token") == null) return error(422, "VALIDATION_FAILED", "fcm_token is required.");
        patient().put("push_token_set", true);
        save();
        return new Response(204, Collections.emptyMap(), null);
    }

    private Response upload(String type, JSONObject body) throws JSONException {
        JSONArray items = body.optJSONArray(Outbox.bodyKey(type));
        if (items == null) return error(400, "BAD_JSON", "Missing list.");
        if (items.length() > Outbox.maxPerCall(type)) return error(413, "BATCH_TOO_LARGE", "Too many items.");
        JSONObject p = patient();
        JSONArray seen = p.getJSONArray("seen_ids");
        Set<String> seenSet = new HashSet<>();
        for (int i = 0; i < seen.length(); i++) seenSet.add(seen.getString(i));
        JSONArray rejected = new JSONArray();
        int accepted = 0;
        boolean highGlucose = false;
        for (int i = 0; i < items.length(); i++) {
            JSONObject it = items.getJSONObject(i);
            String cid = Js.str(it, "client_id");
            String reject = cid == null ? "MISSING_CLIENT_ID" : check(type, it);
            if (reject != null) {
                rejected.put(new JSONObject().put("index", i).put("client_id", cid == null ? JSONObject.NULL : cid)
                        .put("code", reject));
                continue;
            }
            accepted++;
            if (Outbox.DOSE.equals(type)) {   // the contract: the server keeps the latest status of a dose
                JSONObject latest = p.optJSONObject("dose_status");
                if (latest == null) p.put("dose_status", latest = new JSONObject());
                latest.put(cid, Js.str(it, "status"));
            }
            if (seenSet.add(cid)) {
                seen.put(cid);
                JSONObject counts = p.getJSONObject("received");
                counts.put(type, counts.optInt(type) + 1);
                if (Outbox.READING.equals(type) && Metric.BLOOD_GLUCOSE.equals(Js.str(it, "metric"))) {
                    Double v = Js.num(it, "value");
                    if (v != null && v > 250) highGlucose = true;
                }
            }
        }
        while (seen.length() > MAX_SEEN_IDS) seen.remove(0);
        if (highGlucose && !p.optString("high_glucose_day").equals(LocalDate.now().toString())) {
            // The server's own rules can message the patient; this mimics that.
            p.put("high_glucose_day", LocalDate.now().toString());
            addMessage("nudge", "Your sugar has been high today",
                    "A 10-minute walk after dinner may help. Check your level again in 2 hours.", "checkin");
            pushLater(com.careloop.patient.core.api.Push.NEW_MESSAGE);
        }
        save();
        return ok(new JSONObject().put("accepted", accepted).put("rejected", rejected));
    }

    /** A reject code for one upload item, or null when it is accepted. */
    private String check(String type, JSONObject it) throws JSONException {
        Instant now = Instant.now();
        switch (type) {
            case Outbox.READING: {
                String metric = Js.str(it, "metric");
                if (metric == null || !Metric.ALL.contains(metric)) return "UNKNOWN_METRIC";
                if (!Metric.SLEEP_SESSION.equals(metric) && !Metric.unit(metric).equals(Js.str(it, "unit"))) return "BAD_UNIT";
                Instant t = Js.instant(it, it.has("time") ? "time" : "end");
                if (t == null) return "BAD_TIME";
                if (t.isAfter(now.plusSeconds(FUTURE_SLACK_S))) return "FUTURE_TIME";
                JSONObject m = plan().getJSONObject("monitoring");
                LocalDate d = t.atZone(ZoneId.systemDefault()).toLocalDate();
                if (d.isBefore(LocalDate.parse(m.getString("start_date"))) || d.isAfter(LocalDate.parse(m.getString("end_date")))) {
                    return "OUTSIDE_WINDOW";
                }
                Double v = Js.num(it, "value");
                if (Metric.BLOOD_GLUCOSE.equals(metric) && (v == null || !ManualRanges.glucoseOk(v))) return "OUT_OF_RANGE";
                if (Metric.WEIGHT.equals(metric) && (v == null || !ManualRanges.weightOk(v))) return "OUT_OF_RANGE";
                if (Metric.BLOOD_PRESSURE.equals(metric)) {
                    Double s = Js.num(it, "systolic"), di = Js.num(it, "diastolic");
                    if (s == null || di == null || !ManualRanges.systolicOk(s.intValue()) || !ManualRanges.diastolicOk(di.intValue())) {
                        return "OUT_OF_RANGE";
                    }
                }
                return null;
            }
            case Outbox.RESPONSE: {
                JSONObject pack = packById(Js.str(it, "pack_id"));
                if (pack == null) return "UNKNOWN_PACK";
                Set<String> ids = new HashSet<>();
                JSONArray qs = pack.getJSONObject("questionnaire").getJSONArray("questions");
                for (int i = 0; i < qs.length(); i++) ids.add(qs.getJSONObject(i).getString("id"));
                JSONObject answers = Js.obj(it, "answers");
                if (answers == null) return "BAD_ANSWER";
                for (Iterator<String> k = answers.keys(); k.hasNext(); ) if (!ids.contains(k.next())) return "UNKNOWN_QUESTION";
                Instant t = Js.instant(it, "answered_at");
                if (t == null) return "BAD_ANSWER";
                if (t.isAfter(now.plusSeconds(FUTURE_SLACK_S))) return "FUTURE_TIME";
                return null;
            }
            case Outbox.DOSE: {
                String s = Js.str(it, "status");
                if (!"taken".equals(s) && !"skipped".equals(s) && !"missed".equals(s)) return "BAD_STATUS";
                return null;
            }
            case Outbox.PREDICTION: {
                String modelId = Js.str(it, "model_id");
                JSONObject model = assignedModel(modelId);
                boolean previous = modelId != null && modelId.equals(patient().optString("previous_model_id"));
                if (model == null && !previous) return "UNKNOWN_MODEL";
                int expected = model == null ? 5 : model.getJSONArray("inputs").length();
                JSONArray in = it.optJSONArray("inputs");
                if (in == null || in.length() != expected) return "INPUT_MISMATCH";
                Instant t = Js.instant(it, "made_at");
                if (t != null && t.isAfter(now.plusSeconds(FUTURE_SLACK_S))) return "FUTURE_TIME";
                return null;
            }
            default:
                return null;
        }
    }

    private Response messages(String query) throws JSONException {
        answerOldRequests();
        String after = null;
        if (query != null && query.startsWith("after=")) after = android.net.Uri.decode(query.substring(6));
        JSONArray all = patient().getJSONArray("messages");
        JSONArray out = new JSONArray();
        boolean started = after == null;
        boolean more = false;
        for (int i = 0; i < all.length(); i++) {
            JSONObject m = all.getJSONObject(i);
            if (!started) {
                if (m.getString("id").equals(after)) started = true;
                continue;
            }
            if (out.length() == 50) {
                more = true;
                break;
            }
            out.put(m);
        }
        if (!started) out = all;   // an unknown id: send everything
        return ok(new JSONObject().put("messages", out).put("has_more", more));
    }

    private Response createRequest(JSONObject body) throws JSONException {
        String cid = Js.str(body, "client_id");
        String type = Js.str(body, "type");
        String reason = Js.str(body, "reason");
        JSONArray times = body.optJSONArray("preferred_times");
        if (cid == null || type == null || !java.util.Arrays.asList("appointment", "urgent_appointment", "call_back").contains(type)) {
            return error(422, "VALIDATION_FAILED", "Unknown request type.");
        }
        if (reason == null || reason.trim().isEmpty() || reason.length() > 500) {
            return error(422, "VALIDATION_FAILED", "The reason must be 1 to 500 characters.");
        }
        if (times != null && times.length() > 3) return error(422, "VALIDATION_FAILED", "At most 3 preferred times.");
        JSONArray list = patient().getJSONArray("requests");
        for (int i = 0; i < list.length(); i++) {
            JSONObject x = list.getJSONObject(i);
            if (cid.equals(x.optString("client_id"))) return ok(view(x));
        }
        String id = "req_" + (88 + list.length());
        JSONObject x = new JSONObject().put("client_id", cid).put("request_id", id).put("type", type)
                .put("status", "open").put("created_at", Js.iso(Instant.now())).put("updated_at", JSONObject.NULL)
                .put("appointment_id", JSONObject.NULL).put("note", JSONObject.NULL);
        list.put(x);
        save();
        return new Response(201, Collections.emptyMap(), bytes(view(x)));
    }

    private static JSONObject view(JSONObject x) throws JSONException {
        return new JSONObject().put("request_id", x.get("request_id")).put("status", x.get("status"))
                .put("created_at", x.get("created_at"));
    }

    private Response requests() throws JSONException {
        answerOldRequests();
        JSONArray list = patient().getJSONArray("requests");
        JSONArray out = new JSONArray();
        for (int i = 0; i < list.length(); i++) {
            JSONObject x = new JSONObject(list.getJSONObject(i).toString());
            x.remove("client_id");
            out.put(x);
        }
        return ok(new JSONObject().put("requests", out));
    }

    /** The demo care team answers each request two minutes after it arrives. */
    private void answerOldRequests() throws JSONException {
        JSONArray list = patient().getJSONArray("requests");
        boolean planChanged = false, changed = false;
        Instant now = Instant.now();
        for (int i = 0; i < list.length(); i++) {
            JSONObject x = list.getJSONObject(i);
            if (!"open".equals(x.optString("status"))) continue;
            Instant created = Js.instant(x, "created_at");
            if (created == null || Duration.between(created, now).getSeconds() < REQUEST_ANSWER_AFTER_S) continue;
            x.put("updated_at", Js.iso(now));
            changed = true;
            if ("call_back".equals(x.getString("type"))) {
                x.put("status", "called_back").put("note", "A nurse called you back.");
                addMessage("request_update", "Your care team called you back", "Call the clinic if you still need help.", "requests");
            } else {
                boolean urgent = "urgent_appointment".equals(x.getString("type"));
                ZonedDateTime start = LocalDate.now().plusDays(urgent ? 1 : 3).atTime(LocalTime.of(10, 30))
                        .atZone(ZoneId.systemDefault());
                String aptId = "apt_" + (40 + i);
                plan().getJSONArray("appointments").put(appointment(aptId, start, 30, "in_person",
                        "Charles River Medical Center, Clinic 4B", null));
                planChanged = true;
                x.put("status", "scheduled").put("appointment_id", aptId).put("note", "Booked by the clinic.");
                addMessage("request_update", "Your appointment is booked",
                        "See Care for the time and place.", "care");
            }
        }
        if (planChanged) bumpPlan();
        if (changed) {
            save();
            pushLater(com.careloop.patient.core.api.Push.NEW_MESSAGE);
            if (planChanged) pushLater(com.careloop.patient.core.api.Push.CARE_PLAN_CHANGED);
        }
    }

    private Response labFile(String id) throws JSONException {
        JSONArray labs = patient().getJSONArray("labs");
        for (int i = 0; i < labs.length(); i++) {
            JSONObject l = labs.getJSONObject(i);
            if (l.getString("id").equals(id) && l.optBoolean("has_file")) {
                return new Response(200, Collections.singletonMap("Content-Type", "application/pdf"), demoPdf(l));
            }
        }
        return error(404, "NOT_FOUND", "This result has no file.");
    }

    private Response stopSharing() throws JSONException {
        endCurrentPatient();
        save();
        return new Response(204, Collections.emptyMap(), null);
    }

    private Response models(Request r) throws JSONException {
        JSONArray assigned = patient().getJSONArray("models");
        String etag = "\"m" + patient().optInt("models_version", 1) + "\"";
        if (etag.equals(r.header("If-None-Match"))) return new Response(304, Collections.singletonMap("ETag", etag), null);
        return new Response(200, Collections.singletonMap("ETag", etag), bytes(new JSONObject().put("models", assigned)));
    }

    private Response modelFile(String modelId) throws JSONException {
        if (assignedModel(modelId) == null && !modelId.equals(patient().optString("previous_model_id"))) {
            return error(404, "NOT_FOUND", "No such model for this patient.");
        }
        try {
            byte[] b = modelBytes(modelId);
            Map<String, String> h = new HashMap<>();
            h.put("Content-Type", "application/octet-stream");
            h.put("X-Model-SHA256", sha256(b));
            return new Response(200, h, b);
        } catch (IOException e) {
            return error(404, "NOT_FOUND", "No such model file.");
        }
    }

    private Response modelStatus(JSONObject body) throws JSONException {
        if (Js.str(body, "model_id") == null || Js.str(body, "status") == null) {
            return error(422, "VALIDATION_FAILED", "model_id and status are required.");
        }
        patient().put("last_model_status", body);
        save();
        return new Response(204, Collections.emptyMap(), null);
    }

    // ---------------------------------------------------------------- demo switches

    /** Changes the demo patient the way the care team would, then pushes. Returns false when nobody is enrolled. */
    /** The latest status the demo server holds for a dose, or null. For tests. */
    public synchronized String doseStatus(String clientId) {
        try {
            JSONObject latest = patient().optJSONObject("dose_status");
            return latest == null ? null : Js.str(latest, clientId);
        } catch (JSONException e) {
            return null;
        }
    }

    public synchronized boolean simulate(String what) {
        load();
        try {
            if (state.isNull("patient")) return false;
            String push;
            switch (what) {
                case SIM_PRESCRIPTION: changePrescription(); push = "care_plan_changed"; break;
                case SIM_APPOINTMENT: moveAppointment(); push = "care_plan_changed"; break;
                case SIM_MESSAGE:
                    addMessage("review", "Dr. Raman's team reviewed your readings",
                            "Your numbers look steady. Keep taking your medicines.", null);
                    push = "new_message";
                    break;
                case SIM_CHECKIN:
                    addMessage("checkin_request", "Please check in now", "Your care team would like your answers today.", "checkin");
                    push = "checkin_requested";
                    break;
                case SIM_LAB: addLab(); push = "lab_added"; break;
                case SIM_END: endCurrentPatient(); push = "enrollment_ended"; break;
                case SIM_MODEL_NEW: assignModel(MODEL_V2, MODEL_V1); push = "model_available"; break;
                case SIM_MODEL_ROLLBACK: assignModel(MODEL_V1, MODEL_V2); push = "model_available"; break;
                case SIM_MODEL_BAD: assignModel(MODEL_BAD, currentModelId()); push = "model_available"; break;
                default: return false;
            }
            save();
            pushLater(push);
            return true;
        } catch (JSONException e) {
            return false;
        }
    }

    /** Upload counts the demo server has stored, by outbox type. */
    public synchronized Map<String, Integer> receivedCounts() {
        load();
        Map<String, Integer> out = new HashMap<>();
        JSONObject p = state.optJSONObject("patient");
        JSONObject c = p == null ? null : p.optJSONObject("received");
        if (c != null) for (Iterator<String> it = c.keys(); it.hasNext(); ) {
            String k = it.next();
            out.put(k, c.optInt(k));
        }
        return out;
    }

    private void changePrescription() throws JSONException {
        JSONObject rx = plan().getJSONObject("prescription");
        JSONArray meds = rx.getJSONArray("medicines");
        JSONArray next = new JSONArray();
        String today = LocalDate.now().toString();
        for (int i = 0; i < meds.length(); i++) {
            JSONObject m = meds.getJSONObject(i);
            String id = m.getString("medicine_id");
            if (id.equals("med_c")) continue;   // stopped
            if (id.equals("med_a")) m.put("dose", "1000 mg").put("instructions", "with breakfast and dinner");
            next.put(m);
        }
        if (!rx.toString().contains("\"med_d\"")) {
            next.put(medicine("med_d", "Empagliflozin", "10 mg", new String[] {"08:00"}, today, null, "in the morning"));
        }
        rx.put("medicines", next);
        rx.put("version", rx.getInt("version") + 1);
        rx.put("updated_at", Js.iso(Instant.now()));
        bumpPlan();
    }

    private void moveAppointment() throws JSONException {
        JSONArray a = plan().getJSONArray("appointments");
        if (a.length() == 0) return;
        JSONObject first = a.getJSONObject(0);
        Instant start = Js.instant(first, "start").plus(Duration.ofDays(1));
        first.put("start", Js.iso(start)).put("end", Js.iso(start.plus(Duration.ofMinutes(30))));
        bumpPlan();
    }

    private void addLab() throws JSONException {
        JSONArray labs = patient().getJSONArray("labs");
        String id = "lab_" + (20 + labs.length());
        labs.put(lab(id, "Fasting glucose", 142, "mg/dL", "70 to 99", "high", LocalDate.now(),
                "Taken this morning. Keep logging your readings.", false));
    }

    /** The demo model assignment, as endpoint 14 sends it. v3 is a bad file: its sha256 does not match. */
    private JSONObject modelEntry(String modelId) throws JSONException {
        int version = Integer.parseInt(modelId.substring(modelId.lastIndexOf('v') + 1));
        byte[] file;
        try {
            file = modelBytes(modelId);
        } catch (IOException e) {
            throw new JSONException("missing model asset");
        }
        String sha;
        try {
            sha = MODEL_BAD.equals(modelId) ? sha256(modelBytes(MODEL_V1)) : sha256(file);
        } catch (IOException e) {
            throw new JSONException("missing model asset");
        }
        boolean v2 = MODEL_V2.equals(modelId);
        JSONArray inputs = new JSONArray();
        for (String n : new String[] {"glucose_last", "glucose_slope_30m", "steps_60m", "hr_avg_60m", "minutes_since_meal"}) {
            inputs.put(n);
        }
        JSONArray cases = new JSONArray()
                .put(new JSONObject().put("inputs", new JSONArray("[182, 1.8, 120, 82, 45]"))
                        .put("expected", new JSONArray().put(v2 ? 0.74 : 0.71)).put("tolerance", 0.01))
                .put(new JSONObject().put("inputs", new JSONArray("[104, -0.2, 900, 74, 210]"))
                        .put("expected", new JSONArray().put(v2 ? 0.06 : 0.08)).put("tolerance", 0.01));
        return new JSONObject().put("pack_id", "diabetes_t2").put("family", "diabetes-spike").put("model_id", modelId)
                .put("version", version).put("file", "/v1/me/models/" + modelId + "/file").put("sha256", sha)
                .put("size_bytes", file.length).put("feature_spec_version", 2).put("min_app_version", "1.0.0")
                .put("inputs", inputs).put("output", new JSONObject().put("name", "spike_risk_2h").put("nudge_above", 0.6))
                .put("test_cases", cases);
    }

    private byte[] modelBytes(String modelId) throws IOException {
        String asset = MODEL_BAD.equals(modelId) ? MODEL_V2 : modelId;
        try (InputStream in = app.getAssets().open("demo/models/" + asset + ".tflite")) {
            return readAll(in);
        }
    }

    private String currentModelId() throws JSONException {
        JSONArray m = patient().getJSONArray("models");
        return m.length() == 0 ? null : m.getJSONObject(0).getString("model_id");
    }

    /** A rollout or rollback: this patient is now assigned {@code modelId}; {@code previous} may still be served. */
    private void assignModel(String modelId, String previous) throws JSONException {
        JSONObject p = patient();
        p.put("models", new JSONArray().put(modelEntry(modelId)));
        p.put("previous_model_id", previous == null ? JSONObject.NULL : previous);
        p.put("models_version", p.optInt("models_version", 1) + 1);
    }

    // ---------------------------------------------------------------- demo data

    private JSONObject newPatient() throws JSONException {
        JSONObject p = new JSONObject();
        p.put("plan", newPlan(LocalDate.now(), ZoneId.systemDefault()));
        JSONArray messages = new JSONArray();
        p.put("messages", messages);
        p.put("next_message", 120);
        p.put("requests", new JSONArray());
        JSONArray labs = new JSONArray();
        LocalDate start = LocalDate.now().minusDays(3);
        labs.put(lab("lab_14", "HbA1c", 7.9, "%", "4.0 to 5.6", "high", start.minusDays(1),
                "Higher than last time. We will talk at your visit.", true));
        labs.put(lab("lab_15", "LDL cholesterol", 128, "mg/dL", "below 100", "high", start.minusDays(1), null, false));
        labs.put(lab("lab_16", "eGFR", 82, "mL/min", "above 60", "normal", start.minusDays(1), null, false));
        p.put("labs", labs);
        p.put("models", new JSONArray().put(modelEntry(MODEL_V1)));
        p.put("models_version", 1);
        p.put("received", new JSONObject());
        p.put("seen_ids", new JSONArray());
        state.put("patient", p);   // addMessage needs it
        addMessage("review", "Welcome to CareLoop", "Dr. Raman's team will look at your readings every weekday.", null);
        return p;
    }

    private JSONObject newPlan(LocalDate today, ZoneId zone) throws JSONException {
        LocalDate start = today.minusDays(3);
        JSONObject o = new JSONObject();
        o.put("version", 7);
        o.put("patient", new JSONObject().put("first_name", "Ayush").put("preferred_name", "Ayush")
                .put("phone", "(617) 555-0101").put("email", JSONObject.NULL));
        o.put("monitoring", new JSONObject().put("start_date", start.toString())
                .put("end_date", start.plusDays(59).toString()).put("status", "active"));
        o.put("care_team", new JSONObject().put("doctor", "Dr. Priya Raman").put("hospital", "Charles River Medical Center")
                .put("clinic_phone", "(617) 555-0142").put("hours", "8 AM to 8 PM"));
        JSONArray packs = new JSONArray();
        JSONArray conditions = new JSONArray();
        for (String id : new String[] {"diabetes_t2", "hypertension"}) {
            JSONObject pack = new JSONObject(asset("demo/packs/" + id + ".json"));
            packs.put(pack);
            conditions.put(new JSONObject().put("pack_id", id).put("pack_version", pack.getInt("version")));
        }
        o.put("conditions", conditions);
        o.put("packs", packs);
        JSONArray meds = new JSONArray();
        meds.put(medicine("med_a", "Metformin", "500 mg", new String[] {"08:00", "20:00"}, start.toString(), null, "with food"));
        meds.put(medicine("med_b", "Lisinopril", "10 mg", new String[] {"08:00"}, start.toString(), null, null));
        meds.put(medicine("med_c", "Atorvastatin", "20 mg", new String[] {"21:00"}, start.toString(),
                start.plusDays(29).toString(), "at bedtime"));
        o.put("prescription", new JSONObject().put("version", 4).put("updated_at", Js.iso(start.atTime(15, 20).atZone(zone).toInstant()))
                .put("prescribed_by", "Dr. Priya Raman").put("medicines", meds));
        JSONArray appts = new JSONArray();
        appts.put(appointment("apt_31", today.plusDays(2).atTime(15, 30).atZone(zone), 30, "video", null,
                "https://meet.example.com/abc"));
        appts.put(appointment("apt_32", today.plusDays(9).atTime(10, 0).atZone(zone), 45, "in_person",
                "Charles River Medical Center, Clinic 4B", null));
        o.put("appointments", appts);
        o.put("settings", new JSONObject().put("checkin_time", "20:00").put("sync_interval_minutes", 60));
        return o;
    }

    private static JSONObject medicine(String id, String name, String dose, String[] times, String start, String end,
                                       String instructions) throws JSONException {
        JSONArray t = new JSONArray();
        for (String s : times) t.put(s);
        return new JSONObject().put("medicine_id", id).put("name", name).put("dose", dose).put("times_per_day", times.length)
                .put("times", t).put("start_date", start).put("end_date", end == null ? JSONObject.NULL : end)
                .put("instructions", instructions == null ? JSONObject.NULL : instructions);
    }

    private static JSONObject appointment(String id, ZonedDateTime start, int minutes, String type, String location,
                                          String videoUrl) throws JSONException {
        return new JSONObject().put("id", id).put("start", Js.iso(start.toInstant()))
                .put("end", Js.iso(start.plusMinutes(minutes).toInstant())).put("type", type).put("with", "Dr. Priya Raman")
                .put("location", location == null ? JSONObject.NULL : location)
                .put("video_url", videoUrl == null ? JSONObject.NULL : videoUrl).put("status", "confirmed");
    }

    private static JSONObject lab(String id, String name, double value, String unit, String range, String flag,
                                  LocalDate on, String note, boolean hasFile) throws JSONException {
        return new JSONObject().put("id", id).put("test_name", name).put("value", value).put("unit", unit)
                .put("reference_range", range).put("flag", flag).put("collected_on", on.toString())
                .put("note", note == null ? JSONObject.NULL : note).put("has_file", hasFile);
    }

    private void addMessage(String type, String title, String body, String open) throws JSONException {
        JSONObject p = patient();
        int n = p.optInt("next_message", 120) + 1;
        p.put("next_message", n);
        p.getJSONArray("messages").put(new JSONObject().put("id", "msg_" + n).put("type", type)
                .put("created_at", Js.iso(Instant.now())).put("title", title).put("body", body)
                .put("action", open == null ? JSONObject.NULL : new JSONObject().put("open", open)));
    }

    private byte[] demoPdf(JSONObject lab) throws JSONException {
        PdfDocument doc = new PdfDocument();
        PdfDocument.Page page = doc.startPage(new PdfDocument.PageInfo.Builder(595, 842, 1).create());
        Canvas c = page.getCanvas();
        Paint title = new Paint(Paint.ANTI_ALIAS_FLAG);
        title.setTextSize(22f);
        title.setFakeBoldText(true);
        Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        text.setTextSize(14f);
        c.drawText("Charles River Medical Center", 48, 72, title);
        c.drawText("Laboratory report (demo data)", 48, 100, text);
        c.drawText("Test: " + lab.getString("test_name"), 48, 150, text);
        c.drawText("Result: " + lab.get("value") + " " + lab.getString("unit"), 48, 174, text);
        c.drawText("Reference range: " + lab.getString("reference_range"), 48, 198, text);
        c.drawText("Collected on: " + lab.getString("collected_on"), 48, 222, text);
        c.drawText("Synthetic data for a course project. Not a medical record.", 48, 790, text);
        doc.finishPage(page);
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        try {
            doc.writeTo(bos);
        } catch (IOException e) {
            return new byte[0];
        } finally {
            doc.close();
        }
        return bos.toByteArray();
    }

    // ---------------------------------------------------------------- state

    private JSONObject patient() throws JSONException { return state.getJSONObject("patient"); }
    private JSONObject plan() throws JSONException { return patient().getJSONObject("plan"); }

    private void bumpPlan() throws JSONException { plan().put("version", plan().getInt("version") + 1); }

    private JSONObject packById(String id) throws JSONException {
        JSONArray packs = plan().getJSONArray("packs");
        for (int i = 0; i < packs.length(); i++) if (packs.getJSONObject(i).getString("id").equals(id)) return packs.getJSONObject(i);
        return null;
    }

    private JSONObject assignedModel(String modelId) throws JSONException {
        JSONArray m = patient().getJSONArray("models");
        for (int i = 0; i < m.length(); i++) if (m.getJSONObject(i).getString("model_id").equals(modelId)) return m.getJSONObject(i);
        return null;
    }

    /** Ends the enrolled patient: the old token now gets ENROLLMENT_ENDED, and the patient's data is deleted. */
    private void endCurrentPatient() throws JSONException {
        String hash = state.optString("token_hash", "");
        if (!hash.isEmpty()) state.getJSONArray("ended_tokens").put(hash);
        while (state.getJSONArray("ended_tokens").length() > 20) state.getJSONArray("ended_tokens").remove(0);
        state.put("token_hash", "");
        state.put("patient", JSONObject.NULL);
    }

    private void load() {
        if (state != null) return;
        try (InputStream in = file.openRead()) {
            state = new JSONObject(new String(readAll(in), StandardCharsets.UTF_8));
        } catch (IOException | JSONException e) {
            state = new JSONObject();
        }
        try {
            if (!state.has("ended_tokens")) state.put("ended_tokens", new JSONArray());
            if (!state.has("patient")) state.put("patient", JSONObject.NULL);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    private void save() {
        FileOutputStream os = null;
        try {
            os = file.startWrite();
            os.write(state.toString().getBytes(StandardCharsets.UTF_8));
            file.finishWrite(os);
        } catch (IOException e) {
            if (os != null) file.failWrite(os);
        }
    }

    private void pushLater(String type) {
        PushSink sink = pushSink;
        if (sink != null) main.postDelayed(() -> sink.push(type), 1500);
    }

    // ---------------------------------------------------------------- helpers

    private String asset(String name) throws JSONException {
        try (InputStream in = app.getAssets().open(name)) {
            return new String(readAll(in), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new JSONException("missing asset " + name);
        }
    }

    private static Response ok(JSONObject o) { return new Response(200, Collections.emptyMap(), bytes(o)); }

    private static Response error(int status, String code, String message) {
        try {
            JSONObject o = new JSONObject().put("error", new JSONObject().put("code", code).put("message", message));
            Map<String, String> h = new HashMap<>();
            if (status == 429) h.put("Retry-After", "60");
            return new Response(status, h, bytes(o));
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    private static byte[] bytes(JSONObject o) { return o.toString().getBytes(StandardCharsets.UTF_8); }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[16 * 1024];
        int n;
        while ((n = in.read(buf)) != -1) bos.write(buf, 0, n);
        return bos.toByteArray();
    }

    private static String hash(String token) { return sha256(token.getBytes(StandardCharsets.UTF_8)); }

    private static String sha256(byte[] b) {
        try {
            byte[] d = java.security.MessageDigest.getInstance("SHA-256").digest(b);
            StringBuilder sb = new StringBuilder();
            for (byte x : d) sb.append(String.format(Locale.ROOT, "%02x", x));
            return sb.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
