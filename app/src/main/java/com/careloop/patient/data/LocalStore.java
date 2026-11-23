package com.careloop.patient.data;

import android.annotation.SuppressLint;
import android.content.Context;

import com.careloop.patient.Config;
import com.careloop.patient.core.api.LabResult;
import com.careloop.patient.core.api.Message;
import com.careloop.patient.core.sync.Outbox;
import com.careloop.patient.core.api.PatientRequest;
import com.careloop.patient.core.dose.Dose;
import com.careloop.patient.core.json.Js;
import com.careloop.patient.core.plan.CarePlan;
import com.careloop.patient.core.reading.Reading;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Everything the app keeps on the phone. Every call blocks: run it on CareLoopApp.db or a worker thread.
 * Health values, names, and texts are sealed with the vault key; ids, types, and times stay plain for queries.
 */
public final class LocalStore {
    public static final String STATE_NEWEST_MESSAGE_ID = "newest_message_id";
    /** Set after the first message fetch, which can return none, so later fetches notify. */
    public static final String STATE_MESSAGES_FETCHED = "messages_fetched";
    public static final String STATE_MODELS_ETAG = "models_etag";
    public static final String STATE_MODELS_CHECKED_MS = "models_checked_ms";
    public static final String STATE_PUSH_TOKEN_SENT = "push_token_sent";
    public static final String STATE_FULL_SYNC_MS = "full_sync_ms";

    /** A request the patient made that the API has not stored yet. */
    public static final String REQUEST_SENDING = "sending";
    /** A request the API turned down; it will not be sent again. */
    public static final String REQUEST_NOT_SENT = "not_sent";

    @SuppressLint("StaticFieldLeak")   // holds the application context only
    private static volatile LocalStore instance;
    private final Context app;
    private CarePlan planCache;
    private int planCacheVersion = -1;

    private LocalStore(Context app) { this.app = app; }

    public static LocalStore get(Context ctx) {
        LocalStore s = instance;
        if (s == null) {
            synchronized (LocalStore.class) {
                s = instance;
                if (s == null) instance = s = new LocalStore(ctx.getApplicationContext());
            }
        }
        return s;
    }

    public StoreDao dao() { return AppDatabase.get(app).dao(); }

    /** Forgets cached values after the database was deleted. */
    public synchronized void reset() {
        planCache = null;
        planCacheVersion = -1;
    }

    // ---- outbox ----

    public static final class Item {
        /**
         * The row, not the client_id: saving the same client_id again (Taken changed to Skip while a send is
         * on its way) makes a new row, which a finished send must not remove.
         */
        final long rowId;
        public final String clientId;
        public final JSONObject body;
        public final int tries;
        Item(long rowId, String clientId, JSONObject body, int tries) {
            this.rowId = rowId;
            this.clientId = clientId;
            this.body = body;
            this.tries = tries;
        }
    }

    /** Saves an item to send. The same client_id replaces the waiting item (a dose changed from Taken to Skip). */
    public void enqueue(String type, String clientId, JSONObject body) {
        OutboxRow r = new OutboxRow();
        r.clientId = clientId;
        r.type = type;
        r.createdAtMs = System.currentTimeMillis();
        r.body = Sealed.seal(body);
        dao().putOutbox(r);
    }

    /** Saves many items of one type in one transaction (a sync or an import can queue thousands). */
    public void enqueueAll(String type, Map<String, JSONObject> byClientId) {
        if (byClientId.isEmpty()) return;
        List<OutboxRow> rows = new ArrayList<>();
        long now = System.currentTimeMillis();
        for (Map.Entry<String, JSONObject> e : byClientId.entrySet()) {
            OutboxRow r = new OutboxRow();
            r.clientId = e.getKey();
            r.type = type;
            r.createdAtMs = now;
            r.body = Sealed.seal(e.getValue());
            rows.add(r);
        }
        dao().putOutboxAll(rows);
    }

    /** The oldest items of a type. Items that cannot be opened any more are dropped. */
    public List<Item> pending(String type, int limit) {
        List<Item> out = new ArrayList<>();
        List<Long> broken = new ArrayList<>();
        for (OutboxRow r : dao().outbox(type, limit)) {
            JSONObject body = Sealed.open(r.body);
            if (body == null) broken.add(r.id);
            else out.add(new Item(r.id, r.clientId, body, r.tries));
        }
        if (!broken.isEmpty()) dao().removeOutboxRows(broken);
        return out;
    }

    /** Sent, or turned down for good. An item saved again since it was read stays. */
    public void removeFromOutbox(Collection<Item> items) {
        List<Long> ids = new ArrayList<>();
        for (Item it : items) ids.add(it.rowId);
        if (!ids.isEmpty()) dao().removeOutboxRows(ids);
    }

    /**
     * Not sent this time (a 5xx, 429, or no network): counts the try and moves the items behind the others of
     * their type, so the next sync sends those first. Nothing is dropped. An item saved again since it was
     * read is left as it is.
     */
    public void retryLater(Collection<Item> items) {
        AppDatabase.get(app).runInTransaction(() -> {
            for (Item it : items) {
                OutboxRow r = dao().outboxRow(it.rowId);
                if (r == null) continue;
                dao().removeOutboxRows(Collections.singletonList(r.id));
                r.id = 0;   // a new row id: the back of the queue
                r.tries++;
                dao().putOutbox(r);
            }
        });
    }

    public int outboxCount() { return dao().outboxCount(); }

    // ---- care plan ----

    public synchronized void saveCarePlan(JSONObject json, String etag) throws JSONException {
        CarePlan plan = CarePlan.parse(json);
        CarePlanRow r = new CarePlanRow();
        r.version = plan.version;
        r.etag = etag;
        r.savedAtMs = System.currentTimeMillis();
        r.body = Sealed.seal(json);
        dao().putCarePlan(r);
        planCache = plan;
        planCacheVersion = plan.version;
    }

    /** The saved care plan, or null before enroll. */
    public synchronized CarePlan carePlan() {
        CarePlanRow r = dao().carePlan();
        if (r == null) return null;
        if (planCache != null && planCacheVersion == r.version) return planCache;
        JSONObject json = Sealed.open(r.body);
        if (json == null) return null;
        try {
            planCache = CarePlan.parse(json);
            planCacheVersion = r.version;
            return planCache;
        } catch (JSONException e) {
            return null;
        }
    }

    /** The plan whose prescription the patient last saw, or null. */
    public CarePlan seenPlan() {
        CarePlanRow r = dao().carePlanRow(CarePlanRow.SEEN);
        JSONObject json = r == null ? null : Sealed.open(r.body);
        if (json == null) return null;
        try {
            return CarePlan.parse(json);
        } catch (JSONException e) {
            return null;
        }
    }

    /** The patient saw the current prescription ("Got it", or right after enroll). */
    public void markPrescriptionSeen() {
        CarePlanRow r = dao().carePlanRow(CarePlanRow.CURRENT);
        if (r == null) return;
        r.id = CarePlanRow.SEEN;
        dao().putCarePlan(r);
    }

    /** True when the prescription changed since the patient last saw it. */
    public boolean medicinesChanged() {
        CarePlan now = carePlan();
        CarePlan seen = seenPlan();
        return now != null && seen != null && now.prescription.version != seen.prescription.version;
    }

    /**
     * The API accepted a profile change (endpoint 3). The saved plan gets the new contact details now; its ETag is
     * cleared so the next sync fetches the new version.
     */
    public synchronized void updatePatient(JSONObject patient) throws JSONException {
        CarePlanRow r = dao().carePlanRow(CarePlanRow.CURRENT);
        JSONObject json = r == null ? null : Sealed.open(r.body);
        if (json == null || patient == null) return;
        json.put("patient", patient);
        saveCarePlan(json, null);
    }

    public String carePlanEtag() {
        CarePlanRow r = dao().carePlan();
        return r == null ? null : r.etag;
    }

    // ---- readings kept on the phone ----

    /**
     * Saves readings on the phone and queues them, in one transaction. A reading saved here counts as known and
     * is not read again, so the two writes must not be split by a process that dies in between.
     */
    public void saveAndQueueReadings(List<Reading> readings, Map<String, JSONObject> items) {
        AppDatabase.get(app).runInTransaction(() -> {
            saveReadings(readings);
            enqueueAll(com.careloop.patient.core.sync.Outbox.READING, items);
        });
    }

    public void saveReadings(List<Reading> readings) {
        if (readings.isEmpty()) return;
        List<LocalReadingRow> rows = new ArrayList<>();
        for (Reading x : readings) {
            LocalReadingRow r = new LocalReadingRow();
            r.clientId = x.clientId;
            r.metric = x.metric;
            r.timeMs = x.time.toEpochMilli();
            r.body = Sealed.seal(x.toJson());
            rows.add(r);
        }
        dao().insertReadings(rows);
    }

    /** The client ids in {@code ids} that are already on the phone (queued or sent before). */
    public Set<String> knownReadingIds(Collection<String> ids) {
        Set<String> out = new HashSet<>();
        List<String> all = new ArrayList<>(ids);
        for (int i = 0; i < all.size(); i += 500) {
            out.addAll(dao().knownReadingIds(all.subList(i, Math.min(all.size(), i + 500))));
        }
        return out;
    }

    public List<Reading> readingsSince(Instant from) {
        List<Reading> out = new ArrayList<>();
        for (LocalReadingRow r : dao().readingsSince(from.toEpochMilli())) {
            JSONObject o = Sealed.open(r.body);
            if (o != null) out.add(Reading.fromJson(o));
        }
        return out;
    }

    /** Drops readings and past doses the phone no longer needs. */
    public void prune(Instant now) {
        dao().pruneReadings(now.minus(Duration.ofDays(Config.LOCAL_READING_DAYS)).toEpochMilli());
        dao().pruneDoses(now.minus(Duration.ofDays(7)).toEpochMilli());
    }

    // ---- dose schedule ----

    public static final class DoseEntry {
        public final Dose dose;
        public final String status;
        public final Instant recordedAt;   // when it was marked; null while pending
        public final Instant takenAt;      // when the patient says they took it (taken only), which can be earlier
        DoseEntry(Dose dose, String status, Instant recordedAt, Instant takenAt) {
            this.dose = dose;
            this.status = status;
            this.recordedAt = recordedAt;
            this.takenAt = takenAt;
        }
        public boolean isPending() { return Dose.PENDING.equals(status); }
    }

    private static DoseEntry entry(DoseRow r) {
        JSONObject s = Sealed.open(r.state);
        String status = s == null ? Dose.PENDING : Js.str(s, "status");
        Instant at = s == null ? null : Js.instant(s, "recorded_at");
        Instant taken = s == null || !s.has("taken_at") ? at : Js.instant(s, "taken_at");   // older rows: when marked
        Dose d = new Dose(r.prescriptionVersion, r.medicineId, LocalDate.parse(r.date), LocalTime.parse(r.slot),
                Instant.ofEpochMilli(r.scheduledForMs));
        String st = status == null ? Dose.PENDING : status;
        return new DoseEntry(d, st, at, Dose.TAKEN.equals(st) ? taken : null);
    }

    private static byte[] state(String status, Instant at) { return state(status, at, null); }

    private static byte[] state(String status, Instant at, Instant takenAt) {
        try {
            JSONObject o = new JSONObject().put("status", status);
            if (at != null) o.put("recorded_at", Js.iso(at));
            if (takenAt != null) o.put("taken_at", Js.iso(takenAt));
            return Sealed.seal(o);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Saves the schedule built from the prescription. Doses already on the phone keep their status. Doses
     * after {@code from} that are no longer in the schedule (a removed medicine, a moved time) are deleted, and
     * new rows start at {@code from}, so a dose that was due before the app knew about it is never reported
     * as missed. A pending dose takes the schedule's time, so after a time zone change it follows the phone's
     * new zone (08:00 stays 08:00 local) instead of being missed before its reminder.
     */
    public void replaceSchedule(List<Dose> schedule, Instant from) {
        List<DoseRow> rows = new ArrayList<>();
        List<String> keep = new ArrayList<>();
        for (Dose d : schedule) {
            keep.add(d.clientId());
            DoseRow existing = dao().dose(d.clientId());
            if (existing != null) {
                if (existing.scheduledForMs != d.scheduledFor.toEpochMilli() && entry(existing).isPending()) {
                    existing.scheduledForMs = d.scheduledFor.toEpochMilli();
                    rows.add(existing);
                }
                continue;
            }
            if (d.scheduledFor.isBefore(from)) continue;
            DoseRow r = new DoseRow();
            r.clientId = d.clientId();
            r.prescriptionVersion = d.prescriptionVersion;
            r.medicineId = d.medicineId;
            r.date = d.date.toString();
            r.slot = Js.hhmm(d.time);
            r.scheduledForMs = d.scheduledFor.toEpochMilli();
            r.state = state(Dose.PENDING, null);
            rows.add(r);
        }
        if (!rows.isEmpty()) dao().putDoses(rows);
        if (keep.isEmpty()) keep.add("");
        dao().deleteFutureDosesExcept(from.toEpochMilli(), keep);
    }

    public List<DoseEntry> doses(Instant from, Instant to) {
        List<DoseEntry> out = new ArrayList<>();
        for (DoseRow r : dao().doses(from.toEpochMilli(), to.toEpochMilli())) out.add(entry(r));
        return out;
    }

    public DoseEntry dose(String clientId) {
        DoseRow r = dao().dose(clientId);
        return r == null ? null : entry(r);
    }

    public void setDoseStatus(String clientId, String status, Instant at) { setDoseStatus(clientId, status, at, null); }

    /** takenAt: when the patient says they took it, for a taken dose; null otherwise. */
    public void setDoseStatus(String clientId, String status, Instant at, Instant takenAt) {
        DoseRow r = dao().dose(clientId);
        if (r == null) return;
        r.state = state(status, at, Dose.TAKEN.equals(status) ? takenAt : null);
        dao().putDoses(Collections.singletonList(r));
    }

    // ---- messages ----

    public static final class MessageEntry {
        public final Message message;
        public final boolean read;
        /** The patient's own message: still on its way to the care team, or refused by the server. */
        public final boolean sending, notSent;
        MessageEntry(Message message, boolean read, boolean sending, boolean notSent) {
            this.message = message;
            this.read = read;
            this.sending = sending;
            this.notSent = notSent;
        }
    }

    /**
     * Saves messages from endpoint 8 and returns the care team's ones the phone did not have (the patient's own come
     * back too: they replace the copy kept while sending, and are never new to the patient).
     */
    public List<Message> saveMessages(JSONArray items) {
        List<Message> fresh = new ArrayList<>();
        for (int i = 0; i < items.length(); i++) {
            JSONObject o = items.optJSONObject(i);
            if (o == null) continue;
            Message m = Message.parse(o);
            if (m.id == null) continue;
            MessageRow r = new MessageRow();
            r.id = m.id;
            r.createdAtMs = m.createdAt == null ? System.currentTimeMillis() : m.createdAt.toEpochMilli();
            r.body = Sealed.seal(o);
            if (m.fromPatient()) {
                r.read = true;
                if (m.clientId != null) dao().deleteMessage(Message.LOCAL_PREFIX + m.clientId);
                dao().insertMessage(r);
                continue;
            }
            if (dao().insertMessage(r) != -1L) fresh.add(m);
        }
        return fresh;
    }

    /** Oldest first, as a conversation reads. */
    public List<MessageEntry> messages() {
        java.util.Set<String> waiting = new java.util.HashSet<>(dao().outboxIds(Outbox.MESSAGE));
        List<MessageEntry> out = new ArrayList<>();
        for (MessageRow r : dao().messages()) {
            JSONObject o = Sealed.open(r.body);
            if (o == null) continue;
            Message m = Message.parse(o);
            boolean local = m.isLocal();
            out.add(0, new MessageEntry(m, r.read, local && waiting.contains(m.clientId),
                    local && !waiting.contains(m.clientId)));
        }
        return out;
    }

    /**
     * The patient writes to the care team: kept in the thread at once (shown as sending) and queued for POST
     * /v1/me/messages. Returns its client_id.
     */
    public String writeMessage(String text) throws JSONException {
        String clientId = com.careloop.patient.core.reading.ClientIds.random();
        Instant now = Instant.now();
        JSONObject local = Message.local(clientId, text, now);
        JSONObject body = Message.sendBody(clientId, text);
        AppDatabase.get(app).runInTransaction(() -> {
            MessageRow r = new MessageRow();
            r.id = Message.LOCAL_PREFIX + clientId;
            r.createdAtMs = now.toEpochMilli();
            r.read = true;
            r.body = Sealed.seal(local);
            dao().putMessage(r);
            enqueue(Outbox.MESSAGE, clientId, body);
        });
        return clientId;
    }

    /**
     * The server has the patient's message: its copy (with the server's id) replaces the local one. The newest
     * message id is not moved, so care team messages sent in between still come with the next fetch.
     */
    public void messageSent(String clientId, JSONObject saved) {
        Message m = Message.parse(saved);
        AppDatabase.get(app).runInTransaction(() -> {
            dao().deleteMessage(Message.LOCAL_PREFIX + clientId);
            if (m.id == null) return;
            MessageRow r = new MessageRow();
            r.id = m.id;
            r.createdAtMs = m.createdAt == null ? System.currentTimeMillis() : m.createdAt.toEpochMilli();
            r.read = true;
            r.body = Sealed.seal(saved);
            dao().putMessage(r);
        });
    }

    /** Tap to send again: a message the server refused goes back in the outbox as it was. */
    public void sendAgain(String clientId) throws JSONException {
        MessageRow r = dao().message(Message.LOCAL_PREFIX + clientId);
        if (r == null) return;
        JSONObject o = Sealed.open(r.body);
        if (o == null) return;
        enqueue(Outbox.MESSAGE, clientId, Message.sendBody(clientId, Message.parse(o).body));
    }

    /** Takes back a message that was not sent. */
    public void deleteUnsent(String clientId) {
        dao().deleteMessage(Message.LOCAL_PREFIX + clientId);
    }

    public int unreadCount() { return dao().unreadCount(); }
    public void markRead(String id) { dao().markRead(id); }
    public void markAllRead() { dao().markAllRead(); }

    // ---- requests ----

    public static final class RequestEntry {
        public final String clientId;
        public final String requestId;
        public final String type;
        public final String reason;
        public final List<Instant> preferredTimes;
        public final String status;        // a PatientRequest status, REQUEST_SENDING, or REQUEST_NOT_SENT
        public final Instant createdAt;
        public final Instant updatedAt;
        public final String appointmentId;
        public final String note;

        RequestEntry(String clientId, String requestId, JSONObject o) {
            this.clientId = clientId;
            this.requestId = requestId;
            this.type = Js.str(o, "type");
            this.reason = Js.str(o, "reason");
            List<Instant> times = new ArrayList<>();
            for (String s : Js.strings(o, "preferred_times")) {
                Instant t = Js.instant(s);
                if (t != null) times.add(t);
            }
            this.preferredTimes = Collections.unmodifiableList(times);
            this.status = Js.str(o, "status");
            this.createdAt = Js.instant(o, "created_at");
            this.updatedAt = Js.instant(o, "updated_at");
            this.appointmentId = Js.str(o, "appointment_id");
            this.note = Js.str(o, "note");
        }
    }

    /** Saves a request the patient just made, before it is sent. {@code body} is the create body. */
    public void addLocalRequest(JSONObject body, Instant createdAt) throws JSONException {
        JSONObject o = new JSONObject(body.toString());
        o.put("status", REQUEST_SENDING);
        o.put("created_at", Js.iso(createdAt));
        RequestRow r = new RequestRow();
        r.clientId = Js.str(body, "client_id");
        r.createdAtMs = createdAt.toEpochMilli();
        r.body = Sealed.seal(o);
        dao().putRequest(r);
    }

    /** The API stored the request (201, or 200 for a repeat). */
    public void requestAccepted(String clientId, PatientRequest created) throws JSONException {
        RequestRow r = dao().request(clientId);
        if (r == null) return;
        JSONObject o = Sealed.open(r.body);
        if (o == null) return;
        r.requestId = created.requestId;
        o.put("status", created.status);
        if (created.createdAt != null) o.put("created_at", Js.iso(created.createdAt));
        r.body = Sealed.seal(o);
        dao().putRequest(r);
    }

    public void requestNotSent(String clientId) throws JSONException {
        RequestRow r = dao().request(clientId);
        if (r == null) return;
        JSONObject o = Sealed.open(r.body);
        if (o == null) return;
        o.put("status", REQUEST_NOT_SENT);
        r.body = Sealed.seal(o);
        dao().putRequest(r);
    }

    /** Applies the statuses from endpoint 10. Returns the requests whose status changed. */
    public List<RequestEntry> mergeServerRequests(List<PatientRequest> server) throws JSONException {
        List<RequestEntry> changed = new ArrayList<>();
        for (PatientRequest p : server) {
            if (p.requestId == null) continue;
            RequestRow r = dao().requestByServerId(p.requestId);
            JSONObject o;
            if (r == null) {
                r = new RequestRow();
                r.clientId = "server:" + p.requestId;
                r.requestId = p.requestId;
                r.createdAtMs = p.createdAt == null ? System.currentTimeMillis() : p.createdAt.toEpochMilli();
                o = new JSONObject().put("type", p.type);
            } else {
                o = Sealed.open(r.body);
                if (o == null) continue;
            }
            String before = Js.str(o, "status");
            o.put("status", p.status);
            Js.putNullable(o, "updated_at", p.updatedAt == null ? null : Js.iso(p.updatedAt));
            Js.putNullable(o, "appointment_id", p.appointmentId);
            Js.putNullable(o, "note", p.note);
            if (p.createdAt != null) o.put("created_at", Js.iso(p.createdAt));
            r.body = Sealed.seal(o);
            dao().putRequest(r);
            if (before != null && !REQUEST_SENDING.equals(before) && !Objects.equals(before, p.status)) {
                changed.add(new RequestEntry(r.clientId, r.requestId, o));
            }
        }
        return changed;
    }

    public List<RequestEntry> requests() {
        List<RequestEntry> out = new ArrayList<>();
        for (RequestRow r : dao().requests()) {
            JSONObject o = Sealed.open(r.body);
            if (o != null) out.add(new RequestEntry(r.clientId, r.requestId, o));
        }
        return out;
    }

    // ---- labs ----

    /** Replaces the lab list. Returns the ids that are new. */
    public List<String> replaceLabs(JSONArray items) {
        Set<String> before = new HashSet<>();
        for (LabRow r : dao().labs()) before.add(r.id);
        List<LabRow> rows = new ArrayList<>();
        List<String> fresh = new ArrayList<>();
        for (int i = 0; i < items.length(); i++) {
            JSONObject o = items.optJSONObject(i);
            if (o == null) continue;
            LabResult l = LabResult.parse(o);
            if (l.id == null) continue;
            LabRow r = new LabRow();
            r.id = l.id;
            r.collectedOn = l.collectedOn == null ? "" : l.collectedOn.toString();
            r.body = Sealed.seal(o);
            rows.add(r);
            if (!before.contains(l.id)) fresh.add(l.id);
        }
        dao().replaceLabs(rows);
        return fresh;
    }

    public List<LabResult> labs() {
        List<LabResult> out = new ArrayList<>();
        for (LabRow r : dao().labs()) {
            JSONObject o = Sealed.open(r.body);
            if (o != null) out.add(LabResult.parse(o));
        }
        return out;
    }

    // ---- sync state ----

    public String state(String key) { return dao().state(key); }

    /** Clears a state value only if it still holds {@code expected}: a newer value saved meanwhile stays. */
    public void clearStateIf(String key, String expected) {
        AppDatabase.get(app).runInTransaction(() -> {
            if (expected != null && expected.equals(state(key))) setState(key, null);
        });
    }

    /** A state value holding health data: sealed like every other private value, then Base64. */
    public void setSealedState(String key, JSONObject value) {
        setState(key, value == null ? null : android.util.Base64.encodeToString(Sealed.seal(value), android.util.Base64.NO_WRAP));
    }

    /** The value saved with {@link #setSealedState}, or null. */
    public JSONObject sealedState(String key) {
        String v = state(key);
        if (v == null) return null;
        try {
            return Sealed.open(android.util.Base64.decode(v, android.util.Base64.NO_WRAP));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    public long stateLong(String key) {
        String v = state(key);
        try {
            return v == null ? 0L : Long.parseLong(v);
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    public void setState(String key, String value) {
        SyncStateRow r = new SyncStateRow();
        r.key = key;
        r.value = value;
        dao().putState(r);
    }

    /** Counts per outbox type, for the Your data screen. */
    public Map<String, Integer> outboxCounts(List<String> types) {
        Map<String, Integer> out = new HashMap<>();
        for (String t : types) out.put(t, dao().outboxCount(t));
        return out;
    }
}
