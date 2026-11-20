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
import com.careloop.patient.core.dose.Dose;
import com.careloop.patient.core.json.Js;
import com.careloop.patient.core.reading.ManualRanges;
import com.careloop.patient.core.reading.Metric;
import com.careloop.patient.core.sync.Outbox;
import com.careloop.patient.core.model.Features;
import com.careloop.patient.core.watch.AccelChunk;
import com.careloop.patient.core.watch.WatchUpload;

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
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * An offline stand-in for the Mednova API, so the app can be built and demoed without a server. For the five calls
 * the Backend has (enroll, care plan, push token, responses, doses) it answers as the Backend does (branch dhruv):
 * its paths, statuses, JSON shapes, and FastAPI's {"detail": ...} errors, with sign-in the way Firebase and the
 * Backend do it (a token from {@link #signInAnonymously}, 401 without one, 403 when not linked or ended). For the
 * twelve calls the Backend does not have yet, it answers as the contract says. CareLoopApi runs the same code in
 * both modes. State lives in one file in app storage. It counts uploads but does not keep the values.
 *
 * Demo codes, each can be used again: DEMO-PARK (Parkinson's, the Backend's pack, levodopa four times a day) and
 * DEMO-CARE (type 2 diabetes and hypertension, with the on-device model).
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

    // Demo models (tools/make_demo_models.py), one family per demo patient. v3 of each is a bad file.
    private static final String DIABETES_MODEL = "diabetes-spike-v";
    private static final String PARKINSONS_MODEL = "parkinsons-risk-demo-v";

    // Codes are 8 to 12 characters, as the Backend takes them.
    public static final String DEMO_PARKINSONS = "DEMO-PARK";
    public static final String DEMO_CARE = "DEMO-CARE";
    private static final String PARKINSONS = "parkinsons";
    private static final String LEVODOPA = "Levodopa/Carbidopa";

    // The Backend's messages (branch dhruv, app/auth.py and app/firebase.py), so ApiError maps them as it would.
    private static final String MSG_NOT_SIGNED_IN = "Missing or invalid sign-in.";
    private static final String MSG_NOT_LINKED = "This account isn't linked to a patient yet. Enter the code from your discharge sheet.";
    private static final String MSG_ENDED = "Monitoring for this account has ended.";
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
            if (r.method.equals("POST") && path.equals("/v1/enroll")) return enroll(r);
            if (!path.startsWith("/v1/me/")) return detail(404, "Not Found");
            Response auth = checkAuth(r);
            if (auth != null) return auth;
            String key = r.method + " " + path;
            switch (key) {
                case "GET /v1/me/care-plan": return carePlan();
                case "PATCH /v1/me/profile": return profile(body(r));
                case "POST /v1/me/push-token": return pushToken(body(r));
                case "POST /v1/me/readings": return upload(Outbox.READING, body(r));
                case "POST /v1/me/predictions": return upload(Outbox.PREDICTION, body(r));
                case "POST /v1/me/responses": return response(body(r));
                case "POST /v1/me/doses": return doses(body(r));
                case "POST " + WatchUpload.PATH: return watchChunk(body(r));
                case "GET /v1/me/messages": return messages(query);
                case "POST /v1/me/messages": return patientMessage(body(r));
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
            return detail(404, "Not Found");
        } catch (JSONException e) {
            return validation("body", "JSON decode error");
        }
    }

    /**
     * What Firebase Anonymous sign-in gives the phone: an ID token, here a random one the demo server remembers.
     * The Backend accepts any signed-in Firebase user at enroll, and only the linked one after.
     */
    public synchronized String signInAnonymously() {
        load();
        byte[] raw = new byte[32];
        random.nextBytes(raw);
        String token = Base64.encodeToString(raw, Base64.URL_SAFE | Base64.NO_PADDING | Base64.NO_WRAP);
        try {
            JSONArray signedIn = state.getJSONArray("signed_in");
            signedIn.put(hash(token));
            while (signedIn.length() > 50) signedIn.remove(0);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        save();
        return token;
    }

    private static JSONObject body(Request r) throws JSONException {
        if (r.body == null || r.body.length == 0) throw new JSONException("empty body");
        return new JSONObject(new String(r.body, StandardCharsets.UTF_8));
    }

    /** The Backend's checks (app/auth.py): a known sign-in (401), linked to a patient (403), still monitored (403). */
    private Response checkAuth(Request r) throws JSONException {
        String hash = signedInHash(r);
        if (hash == null) return detail(401, MSG_NOT_SIGNED_IN);
        if (contains(state.getJSONArray("ended_tokens"), hash)) return detail(403, MSG_ENDED);
        if (!hash.equals(state.optString("token_hash")) || state.isNull("patient")) return detail(403, MSG_NOT_LINKED);
        return null;
    }

    /** The hash of a token this server signed in, or null when there is no Bearer token or it is unknown. */
    private String signedInHash(Request r) throws JSONException {
        String h = r.header("Authorization");
        String token = h != null && h.startsWith("Bearer ") ? h.substring(7) : null;
        if (token == null) return null;
        String hash = hash(token);
        return contains(state.getJSONArray("signed_in"), hash) ? hash : null;
    }

    // ---------------------------------------------------------------- endpoints

    private Response enroll(Request r) throws JSONException {
        String hash = signedInHash(r);
        if (hash == null) return detail(401, MSG_NOT_SIGNED_IN);
        JSONObject body = body(r);
        String code = Js.str(body, "code");
        if (code == null || code.length() < 8 || code.length() > 12) return validation("code", "String should have 8 to 12 characters");
        String demo = Bodies.normalizeCode(code);
        if (!DEMO_PARKINSONS.equals(demo) && !DEMO_CARE.equals(demo)) {
            return detail(400, "This code is invalid or has expired. Ask your care team for a new one.");
        }
        if (hash.equals(state.optString("token_hash")) && !state.isNull("patient")) {
            return detail(409, "This account is already linked to a patient.");
        }
        endCurrentPatient();
        state.put("token_hash", hash);
        state.put("patient", newPatient(DEMO_PARKINSONS.equals(demo)));
        save();
        JSONObject plan = plan();
        return ok(new JSONObject().put("patient_name", patientName(plan)).put("conditions", conditionIds(plan))
                .put("monitoring_days", monitoringDays(plan)));
    }

    /** GET /v1/me/care-plan as the Backend sends it (CarePlanResponse): no ETag, versions, dates, or settings. */
    private Response carePlan() throws JSONException {
        JSONObject p = plan();
        JSONObject rx = p.getJSONObject("prescription");
        JSONArray prescriptions = new JSONArray();
        JSONArray meds = rx.getJSONArray("medicines");
        for (int i = 0; i < meds.length(); i++) {
            JSONObject m = meds.getJSONObject(i);
            prescriptions.put(new JSONObject().put("name", m.get("name")).put("dose", m.get("dose"))
                    .put("times", m.get("times")).put("id", m.get("medicine_id")));
        }
        LocalDate start = LocalDate.parse(p.getJSONObject("monitoring").getString("start_date"));
        JSONObject out = new JSONObject();
        out.put("patient_name", patientName(p));
        out.put("conditions", conditionIds(p));
        out.put("monitoring_days", monitoringDays(p));
        out.put("enrolled_at", Js.iso(start.atTime(9, 5).atZone(ZoneId.systemDefault()).toInstant()));
        out.put("packs", p.getJSONArray("packs"));
        // The Backend's care_team and appointments are untyped lists; the demo fills them with the contract's items.
        out.put("care_team", new JSONArray().put(p.getJSONObject("care_team")));
        out.put("prescriptions", prescriptions);
        out.put("appointments", p.getJSONArray("appointments"));
        out.put("lab_results", new JSONArray());
        return ok(out);
    }

    private static String patientName(JSONObject plan) throws JSONException {
        return plan.getJSONObject("patient").getString("first_name");
    }

    private static JSONArray conditionIds(JSONObject plan) throws JSONException {
        JSONArray out = new JSONArray();
        JSONArray c = plan.getJSONArray("conditions");
        for (int i = 0; i < c.length(); i++) out.put(c.getJSONObject(i).getString("pack_id"));
        return out;
    }

    private static int monitoringDays(JSONObject plan) throws JSONException {
        JSONObject m = plan.getJSONObject("monitoring");
        return (int) java.time.temporal.ChronoUnit.DAYS.between(LocalDate.parse(m.getString("start_date")),
                LocalDate.parse(m.getString("end_date"))) + 1;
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
        String t = Js.str(body, "push_token");
        if (t == null || t.length() < 10) return validation("push_token", "String should have at least 10 characters");
        patient().put("push_token_set", true);
        save();
        return new Response(204, Collections.emptyMap(), null);
    }

    /** POST /v1/me/responses as the Backend takes it: one condition's answers, checked against its pack. */
    private Response response(JSONObject body) throws JSONException {
        String condition = Js.str(body, "condition");
        Instant answeredAt = Js.instant(body, "answered_at");
        JSONObject answers = Js.obj(body, "answers");
        if (condition == null || answeredAt == null || answers == null || answers.length() == 0) {
            return validation("answers", "Field required");
        }
        JSONObject pack = packById(condition);
        if (pack == null) return detail(422, "This patient isn't monitored for that condition.");
        Map<String, String> types = new HashMap<>();
        Map<String, List<String>> options = new HashMap<>();
        JSONArray qs = pack.getJSONObject("questionnaire").getJSONArray("questions");
        for (int i = 0; i < qs.length(); i++) {
            types.put(qs.getJSONObject(i).getString("id"), qs.getJSONObject(i).getString("type"));
            options.put(qs.getJSONObject(i).getString("id"), Js.strings(qs.getJSONObject(i), "options"));
        }
        for (Iterator<String> k = answers.keys(); k.hasNext(); ) {
            String id = k.next();
            Object v = answers.get(id);
            String type = types.get(id);
            if (type == null) return detail(422, "Unknown question: " + id);
            // The Backend's own checks (app/packs.py): a choice is one of its options. Multi answers pass as they are.
            if ("choice".equals(type) && !options.get(id).contains(v)) return detail(422, id + " needs one of " + options.get(id));
            if ("yes_no".equals(type) && !(v instanceof Boolean)) return detail(422, id + " needs true or false");
            if ("scale_0_3".equals(type) && !(v instanceof Number && ((Number) v).doubleValue() == Math.rint(((Number) v).doubleValue())
                    && ((Number) v).intValue() >= 0 && ((Number) v).intValue() <= 3)) {
                return detail(422, id + " needs a number from 0 to 3");
            }
        }
        count(Outbox.RESPONSE, Js.str(body, "client_id"));
        save();
        return new Response(201, Collections.emptyMap(), bytes(new JSONObject().put("id", java.util.UUID.randomUUID().toString())
                .put("condition", condition).put("pack_version", pack.getInt("version"))));
    }

    /**
     * POST /v1/me/doses as the Backend takes it: medicines of this patient's prescription; taken (with taken_at),
     * skipped, or undone (with its client_id). One dose per client_id, the latest; undone removes it.
     */
    private Response doses(JSONObject body) throws JSONException {
        JSONArray items = body.optJSONArray("doses");
        if (items == null || items.length() == 0 || items.length() > Dose.MAX_PER_CALL) {
            return validation("doses", "List should have 1 to 200 items");
        }
        JSONArray known = patient().getJSONArray("medicine_ids");
        for (int i = 0; i < items.length(); i++) {
            JSONObject it = items.getJSONObject(i);
            String status = it.has("status") ? Js.str(it, "status") : Dose.TAKEN;
            if (!Dose.TAKEN.equals(status) && !Dose.SKIPPED.equals(status) && !Dose.UNDONE.equals(status)) {
                return validation("status", "Input should be 'taken', 'skipped' or 'undone'");
            }
            if (Dose.TAKEN.equals(status) && Js.instant(it, "taken_at") == null) {
                return validation("taken_at", "Value error, A taken dose needs taken_at.");
            }
            if (Dose.UNDONE.equals(status) && Js.str(it, "client_id") == null) {
                return validation("client_id", "Value error, Undoing a dose needs the client_id it was sent with.");
            }
            if (!contains(known, Js.str(it, "medicine_id"))) {
                return detail(422, "One or more medicines aren't on this patient's prescription.");
            }
        }
        JSONObject latest = patient().optJSONObject("dose_status");
        if (latest == null) patient().put("dose_status", latest = new JSONObject());
        for (int i = 0; i < items.length(); i++) {
            JSONObject it = items.getJSONObject(i);
            String cid = Js.str(it, "client_id");
            String status = it.has("status") ? Js.str(it, "status") : Dose.TAKEN;
            if (cid != null && Dose.UNDONE.equals(status)) latest.remove(cid);
            else if (cid != null) latest.put(cid, status);
            count(Outbox.DOSE, cid);
        }
        save();
        return new Response(201, Collections.emptyMap(), bytes(new JSONObject().put("saved", items.length())));
    }

    /**
     * POST /v1/me/watch-chunks, the call the app asks the Backend for: one wrist movement chunk, base64, checked
     * against its sha256 and its own header. The demo counts it and its worn minutes; it keeps no samples.
     */
    private Response watchChunk(JSONObject body) throws JSONException {
        String data = Js.str(body, "data");
        String cid = Js.str(body, "client_id");
        if (data == null || cid == null) return validation("data", "Field required");
        byte[] encoded;
        AccelChunk c;
        try {
            encoded = Base64.decode(data, Base64.DEFAULT);
            c = AccelChunk.decode(encoded);
        } catch (IllegalArgumentException | IOException e) {
            return detail(422, "The chunk is not a CLA1 chunk.");
        }
        if (!AccelChunk.sha256(encoded).equals(Js.str(body, "sha256")) || c.samples() != Js.integer(body, "samples", -1)
                || !c.clientId().equals(cid)) {
            return detail(422, "The chunk does not match its description.");
        }
        JSONObject p = patient();
        if (!contains(p.getJSONArray("seen_ids"), cid)) p.put("watch_minutes", p.optInt("watch_minutes") + Js.integer(body, "worn_minutes", 0));
        count(Outbox.WATCH, cid);
        save();
        return new Response(201, Collections.emptyMap(), bytes(new JSONObject().put("id", java.util.UUID.randomUUID().toString())
                .put("client_id", cid)));
    }

    /** Counts an upload once per client_id, for the demo tools and the tests. */
    private void count(String type, String clientId) throws JSONException {
        JSONObject p = patient();
        JSONArray seen = p.getJSONArray("seen_ids");
        if (clientId != null && contains(seen, clientId)) return;
        if (clientId != null) seen.put(clientId);
        while (seen.length() > MAX_SEEN_IDS) seen.remove(0);
        JSONObject counts = p.getJSONObject("received");
        counts.put(type, counts.optInt(type) + 1);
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

    /** POST /v1/me/messages as the Backend takes it: the patient writes; the same client_id keeps the first copy. */
    private Response patientMessage(JSONObject body) throws JSONException {
        String clientId = Js.str(body, "client_id");
        String text = Js.str(body, "body");
        if (clientId == null || clientId.isEmpty()) return validation("client_id", "Field required");
        if (text == null || text.trim().isEmpty() || text.length() > com.careloop.patient.core.api.Message.MAX_BODY) {
            return validation("body", "String should have 1 to 1000 characters");
        }
        JSONArray all = patient().getJSONArray("messages");
        for (int i = 0; i < all.length(); i++) {
            JSONObject m = all.getJSONObject(i);
            if ("patient".equals(m.optString("sender")) && clientId.equals(m.optString("client_id"))) {
                return new Response(200, Collections.emptyMap(), bytes(m));
            }
        }
        JSONObject p = patient();
        int n = p.optInt("next_message", 120) + 1;
        p.put("next_message", n);
        JSONObject m = new JSONObject().put("id", "msg_" + n).put("type", "patient").put("sender", "patient")
                .put("client_id", clientId).put("created_at", Js.iso(Instant.now())).put("title", "")
                .put("body", text.trim()).put("action", JSONObject.NULL);
        all.put(m);
        save();
        return new Response(201, Collections.emptyMap(), bytes(m));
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
                case SIM_MODEL_NEW:
                    assignModel(model(2), model(1));
                    push = "model_available";
                    break;
                case SIM_MODEL_ROLLBACK:
                    assignModel(model(1), model(2));
                    push = "model_available";
                    break;
                case SIM_MODEL_BAD:
                    assignModel(model(3), currentModelId());
                    push = "model_available";
                    break;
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

    /**
     * What a clinician's PUT .../prescription does on the Backend: the whole list is replaced, so every medicine,
     * changed or not, gets a new id. For Parkinson's the demo moves the levodopa doses an hour earlier (wearing off
     * before the next dose) and adds amantadine at night. Otherwise it stops Atorvastatin, raises Metformin, and
     * adds Empagliflozin.
     */
    private void changePrescription() throws JSONException {
        JSONObject rx = plan().getJSONObject("prescription");
        JSONArray meds = rx.getJSONArray("medicines");
        JSONArray next = new JSONArray();
        String today = LocalDate.now().toString();
        boolean parkinsons = isParkinsons();
        for (int i = 0; i < meds.length(); i++) {
            JSONObject m = meds.getJSONObject(i);
            String name = m.getString("name");
            if (name.equals("Atorvastatin")) continue;   // stopped
            if (name.equals("Metformin")) m.put("dose", "1000 mg").put("instructions", "with breakfast and dinner");
            if (name.equals(LEVODOPA)) m.put("times", new JSONArray().put("07:00").put("11:00").put("15:00").put("19:00"));
            next.put(m.put("medicine_id", newMedicineId()));
        }
        if (parkinsons && !rx.toString().contains("\"Amantadine ER\"")) {
            next.put(medicine(newMedicineId(), "Amantadine ER", "137 mg", new String[] {"20:00"}, today, null, "at bedtime"));
        } else if (!parkinsons && !rx.toString().contains("\"Empagliflozin\"")) {
            next.put(medicine(newMedicineId(), "Empagliflozin", "10 mg", new String[] {"08:00"}, today, null, "in the morning"));
        }
        rx.put("medicines", next);
        rememberMedicines(patient());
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
        if (isParkinsons()) {
            labs.put(lab(id, "Vitamin B12", 240, "pg/mL", "200 to 900", "normal", LocalDate.now(),
                    "Near the low end. Levodopa can lower B12; we will check it again in three months.", false));
        } else {
            labs.put(lab(id, "Fasting glucose", 142, "mg/dL", "70 to 99", "high", LocalDate.now(),
                    "Taken this morning. Keep logging your readings.", false));
        }
    }

    private boolean isParkinsons() throws JSONException {
        return packById(PARKINSONS) != null;
    }

    /** This patient's demo model id at a version. */
    private String model(int version) throws JSONException {
        return (isParkinsons() ? PARKINSONS_MODEL : DIABETES_MODEL) + version;
    }

    /**
     * The demo model assignment, as endpoint 14 sends it. v3 is a bad file: its sha256 does not match. The
     * Parkinson's demo model reads feature spec 3 (the wrist) and has made-up weights, like the diabetes one.
     */
    private JSONObject modelEntry(String modelId) throws JSONException {
        int version = Integer.parseInt(modelId.substring(modelId.lastIndexOf('v') + 1));
        String family = modelId.substring(0, modelId.lastIndexOf('v') + 1);   // "...-v"
        boolean parkinsons = family.equals(PARKINSONS_MODEL);
        byte[] file;
        try {
            file = modelBytes(modelId);
        } catch (IOException e) {
            throw new JSONException("missing model asset");
        }
        String sha;
        try {
            sha = version == 3 ? sha256(modelBytes(family + 1)) : sha256(file);
        } catch (IOException e) {
            throw new JSONException("missing model asset");
        }
        boolean v2 = version == 2;
        if (parkinsons) return parkinsonsModelEntry(modelId, version, sha, file.length, v2);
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

    private JSONObject parkinsonsModelEntry(String modelId, int version, String sha, int size, boolean v2)
            throws JSONException {
        JSONArray cases = new JSONArray()
                .put(new JSONObject().put("inputs", new JSONArray("[0.03, 0.03, 0.08, 0.6, 0.08, 0.12, 1.2]"))
                        .put("expected", new JSONArray().put(v2 ? 0.9883 : 0.9896)).put("tolerance", 0.01))
                .put(new JSONObject().put("inputs", new JSONArray("[0.07, 0.06, 0.17, 0.12, 0.011, 0.014, 0.157]"))
                        .put("expected", new JSONArray().put(v2 ? 0.1031 : 0.1142)).put("tolerance", 0.01));
        return new JSONObject().put("pack_id", PARKINSONS).put("family", "parkinsons-risk").put("model_id", modelId)
                .put("version", version).put("file", "/v1/me/models/" + modelId + "/file").put("sha256", sha)
                .put("size_bytes", size).put("feature_spec_version", 3).put("min_app_version", "1.0.0")
                .put("inputs", new JSONArray(Features.SPEC_3))
                .put("output", new JSONObject().put("name", "off_risk").put("nudge_above", 0.8))
                .put("test_cases", cases);
    }

    private byte[] modelBytes(String modelId) throws IOException {
        String asset = modelId.endsWith("v3") ? modelId.substring(0, modelId.length() - 1) + "2" : modelId;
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

    /** A new demo patient: Parkinson's (DEMO-PARK), or type 2 diabetes and hypertension (DEMO-CARE). */
    private JSONObject newPatient(boolean parkinsons) throws JSONException {
        JSONObject p = new JSONObject();
        p.put("plan", parkinsons ? newParkinsonsPlan(LocalDate.now(), ZoneId.systemDefault())
                : newCarePlan(LocalDate.now(), ZoneId.systemDefault()));
        JSONArray messages = new JSONArray();
        p.put("messages", messages);
        p.put("next_message", 120);
        p.put("requests", new JSONArray());
        JSONArray labs = new JSONArray();
        LocalDate start = LocalDate.now().minusDays(3);
        if (parkinsons) {
            labs.put(lab("lab_14", "Vitamin B12", 310, "pg/mL", "200 to 900", "normal", start.minusDays(1),
                    "Checked because levodopa can lower it. This is fine.", true));
            labs.put(lab("lab_15", "Vitamin D", 22, "ng/mL", "30 to 100", "low", start.minusDays(1),
                    "A little low. We will talk about a supplement at your visit.", false));
        } else {
            labs.put(lab("lab_14", "HbA1c", 7.9, "%", "4.0 to 5.6", "high", start.minusDays(1),
                    "Higher than last time. We will talk at your visit.", true));
            labs.put(lab("lab_15", "LDL cholesterol", 128, "mg/dL", "below 100", "high", start.minusDays(1), null, false));
            labs.put(lab("lab_16", "eGFR", 82, "mL/min", "above 60", "normal", start.minusDays(1), null, false));
        }
        p.put("labs", labs);
        p.put("models", new JSONArray().put(modelEntry((parkinsons ? PARKINSONS_MODEL : DIABETES_MODEL) + 1)));
        p.put("models_version", 1);
        p.put("received", new JSONObject());
        p.put("seen_ids", new JSONArray());
        p.put("medicine_ids", new JSONArray());
        rememberMedicines(p);
        state.put("patient", p);   // addMessage needs it
        addMessage("review", "Welcome to CareLoop", parkinsons
                ? "Dr. Raman's team will look at your check-ins and your doses every weekday."
                : "Dr. Raman's team will look at your readings every weekday.", null);
        return p;
    }

    /** The Parkinson's demo: the Backend's pack, levodopa four times a day, and a 30-day window. */
    private JSONObject newParkinsonsPlan(LocalDate today, ZoneId zone) throws JSONException {
        LocalDate start = today.minusDays(3);
        JSONArray meds = new JSONArray();
        meds.put(medicine(newMedicineId(), LEVODOPA, "100/25 mg", new String[] {"08:00", "12:00", "16:00", "20:00"},
                start.toString(), null, "30 minutes before a meal"));
        return newPlan(new String[] {PARKINSONS}, start, start.plusDays(29), meds,
                "Charles River Medical Center, Movement Disorders Clinic", today, zone);
    }

    /** The diabetes and hypertension demo, with the on-device model. */
    private JSONObject newCarePlan(LocalDate today, ZoneId zone) throws JSONException {
        LocalDate start = today.minusDays(3);
        JSONArray meds = new JSONArray();
        meds.put(medicine(newMedicineId(), "Metformin", "500 mg", new String[] {"08:00", "20:00"}, start.toString(), null, "with food"));
        meds.put(medicine(newMedicineId(), "Lisinopril", "10 mg", new String[] {"08:00"}, start.toString(), null, null));
        meds.put(medicine(newMedicineId(), "Atorvastatin", "20 mg", new String[] {"21:00"}, start.toString(),
                start.plusDays(29).toString(), "at bedtime"));
        return newPlan(new String[] {"diabetes_t2", "hypertension"}, start, start.plusDays(59), meds,
                "Charles River Medical Center, Clinic 4B", today, zone);
    }

    private JSONObject newPlan(String[] packIds, LocalDate start, LocalDate end, JSONArray meds, String clinic,
                               LocalDate today, ZoneId zone) throws JSONException {
        JSONObject o = new JSONObject();
        o.put("version", 7);
        o.put("patient", new JSONObject().put("first_name", "Ayush").put("preferred_name", "Ayush")
                .put("phone", "(617) 555-0101").put("email", JSONObject.NULL));
        o.put("monitoring", new JSONObject().put("start_date", start.toString())
                .put("end_date", end.toString()).put("status", "active"));
        o.put("care_team", new JSONObject().put("doctor", "Dr. Priya Raman").put("hospital", "Charles River Medical Center")
                .put("clinic_phone", "(617) 555-0142").put("hours", "8 AM to 8 PM"));
        JSONArray packs = new JSONArray();
        JSONArray conditions = new JSONArray();
        for (String id : packIds) {
            JSONObject pack = new JSONObject(asset("demo/packs/" + id + ".json"));
            packs.put(pack);
            conditions.put(new JSONObject().put("pack_id", id).put("pack_version", pack.getInt("version")));
        }
        o.put("conditions", conditions);
        o.put("packs", packs);
        o.put("prescription", new JSONObject().put("version", 4).put("updated_at", Js.iso(start.atTime(15, 20).atZone(zone).toInstant()))
                .put("prescribed_by", "Dr. Priya Raman").put("medicines", meds));
        JSONArray appts = new JSONArray();
        appts.put(appointment("apt_31", today.plusDays(2).atTime(15, 30).atZone(zone), 30, "video", null,
                "https://meet.example.com/abc"));
        appts.put(appointment("apt_32", today.plusDays(9).atTime(10, 0).atZone(zone), 45, "in_person", clinic, null));
        o.put("appointments", appts);
        o.put("settings", new JSONObject().put("checkin_time", "20:00").put("sync_interval_minutes", 60));
        return o;
    }

    /** The Backend gives each prescribed medicine a UUID. */
    private static String newMedicineId() { return java.util.UUID.randomUUID().toString(); }

    /** Every medicine id this patient was prescribed: the Backend keeps old prescriptions, and doses may name them. */
    private static void rememberMedicines(JSONObject patient) throws JSONException {
        JSONArray known = patient.getJSONArray("medicine_ids");
        JSONArray meds = patient.getJSONObject("plan").getJSONObject("prescription").getJSONArray("medicines");
        for (int i = 0; i < meds.length(); i++) {
            String id = meds.getJSONObject(i).getString("medicine_id");
            if (!contains(known, id)) known.put(id);
        }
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
            if (!state.has("signed_in")) state.put("signed_in", new JSONArray());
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

    /** The contract's error body, for the calls the Backend does not have yet. */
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

    /** FastAPI's error body, as the Backend sends it: {"detail": "..."}. */
    private static Response detail(int status, String message) {
        try {
            return new Response(status, Collections.emptyMap(), bytes(new JSONObject().put("detail", message)));
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    /** FastAPI's 422 for a body that does not fit the schema: a list of field problems. */
    private static Response validation(String field, String message) {
        try {
            JSONObject problem = new JSONObject().put("type", "value_error")
                    .put("loc", new JSONArray().put("body").put(field)).put("msg", message);
            return new Response(422, Collections.emptyMap(), bytes(new JSONObject().put("detail", new JSONArray().put(problem))));
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    private static boolean contains(JSONArray a, String s) {
        if (s == null) return false;
        for (int i = 0; i < a.length(); i++) if (s.equals(a.optString(i))) return true;
        return false;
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
