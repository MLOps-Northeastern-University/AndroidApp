package com.careloop.patient.sync;

import android.content.Context;
import android.util.Log;

import com.careloop.patient.CareLoopApp;
import com.careloop.patient.Config;
import com.careloop.patient.Prefs;
import com.careloop.patient.R;
import com.careloop.patient.core.api.ApiError;
import com.careloop.patient.core.api.Message;
import com.careloop.patient.core.api.PatientRequest;
import com.careloop.patient.core.api.UploadResult;
import com.careloop.patient.core.json.Js;
import com.careloop.patient.core.plan.CarePlan;
import com.careloop.patient.core.plan.Monitoring;
import com.careloop.patient.core.reading.Reading;
import com.careloop.patient.core.sync.CallOutcome;
import com.careloop.patient.core.sync.Outbox;
import com.careloop.patient.core.watch.WatchUpload;
import com.careloop.patient.data.LocalStore;
import com.careloop.patient.health.HealthConnectGateway;
import com.careloop.patient.health.ReadingsCollector;
import com.careloop.patient.checkin.CheckIns;
import com.careloop.patient.meds.Medicines;
import com.careloop.patient.model.ModelManager;
import com.careloop.patient.model.ModelScorer;
import com.careloop.patient.push.PushSetup;
import com.careloop.patient.safety.Safety;
import com.careloop.patient.net.ApiException;
import com.careloop.patient.net.ApiProvider;
import com.careloop.patient.net.CareLoopApi;
import com.careloop.patient.net.PatientAuth;
import com.careloop.patient.notify.Notifications;
import com.careloop.patient.privacy.Cleanup;
import com.careloop.patient.privacy.WindowGuard;
import com.careloop.patient.reminders.Alarms;
import com.careloop.patient.watch.WatchChunks;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * One sync, in the contract's order: read Health Connect into the outbox, run the model, send the outbox
 * (readings, predictions, answers, doses, requests), fetch the care plan, fetch messages and request statuses,
 * check the model assignment, and fetch labs when asked. Logs hold counts and codes, never values.
 */
public final class SyncEngine {
    public static final int OK = 0;
    public static final int RETRY = 1;        // keep the outbox, try again with backoff when online
    public static final int WAIT = 2;         // 429: try again after Retry-After
    public static final int ENDED = 3;        // monitoring ended; local data is gone
    public static final int SIGNED_OUT = 4;   // 401 UNAUTHORIZED; local data is gone, enroll again
    public static final int NOT_ENROLLED = 5;
    public static final int NEW = 6;          // refreshMessages only: OK, and a new message came in

    /**
     * The 15-minute local run reads only this far back: enough for the model's inputs. Late data and sleep
     * sessions (written on waking, starting hours earlier) come with the sync's 2-day re-read.
     */
    static final Duration LOCAL_LOOKBACK = Duration.ofHours(3);

    /** A sync started by a patient action this soon after a full sync only sends the outbox. */
    static final Duration SEND_ONLY_WITHIN = Duration.ofSeconds(60);
    private static final int MAX_CALLS_PER_TYPE = 20;
    private static final int MAX_MESSAGE_PAGES = 5;

    /** What became of an outbox item: the API took it, rejected it, it was dropped, it waits to retry, or it is kept. */
    public static final String ITEM_SENT = "sent", ITEM_REJECTED = "rejected", ITEM_DROPPED = "dropped",
            ITEM_RETRY = "retry", ITEM_KEPT = "kept";

    /** Hears what became of each watch chunk and batch item (the debug tools' live feed). Codes only, no values. */
    public interface ItemListener { void item(String type, String clientId, String outcome, String code); }

    /** Set by the debug and staging tools; null in release builds. */
    public static volatile ItemListener itemListener;

    private static void tell(String type, List<LocalStore.Item> items, String outcome, String code) {
        ItemListener l = itemListener;
        if (l == null) return;
        for (LocalStore.Item it : items) {
            try {
                l.item(type, it.clientId, outcome, code);
            } catch (RuntimeException e) {
                Log.w(Config.TAG, "item listener failed: " + e.getClass().getSimpleName());
            }
        }
    }

    public static final class Options {
        public String reason = WorkScheduler.REASON_MANUAL;
        public boolean models;   // after a model_available push
        public boolean labs;     // after a lab_added push
    }

    public static final class Report {
        public int outcome = OK;
        public long retryAfterSeconds = -1;
        public int queued;
        public int sent;
    }

    /** Thrown inside a sync to stop it with an outcome. */
    private static final class Stop extends Exception {
        final int outcome;
        final long retryAfter;
        Stop(int outcome, long retryAfter) {
            super(null, null, false, false);
            this.outcome = outcome;
            this.retryAfter = retryAfter;
        }
    }

    private SyncEngine() {}

    public static synchronized Report run(Context ctx, Options o) {
        Context app = ctx.getApplicationContext();
        Report report = new Report();
        Prefs prefs = Prefs.get(app);
        if (!prefs.isEnrolled() || prefs.isEnded()) {
            report.outcome = NOT_ENROLLED;
            return report;
        }
        if (WindowGuard.isOver(app, LocalDate.now())) {
            Cleanup.run(app, Prefs.ENDED_BY_CARE_TEAM);
            report.outcome = ENDED;
            CareLoopApp.notifyEnded(app);
            return report;
        }
        String token = PatientAuth.token(app);
        if (token == null && !PatientAuth.goneForGood(app)) {
            // The Keystore did not answer, or Firebase could not renew the token offline. Signing out cannot be
            // undone, so only try again later.
            Log.w(Config.TAG, "token not available just now; will retry");
            report.outcome = RETRY;
            return report;
        }
        LocalStore store = LocalStore.get(app);
        CarePlan plan = token == null ? null : store.carePlan();
        if (token == null || plan == null) {
            // The vault key is gone (for example a restored phone), or the Firebase sign-in is gone.
            Cleanup.run(app, Prefs.ENDED_SIGNED_OUT);
            report.outcome = SIGNED_OUT;
            CareLoopApp.notifyEnded(app);
            return report;
        }
        CareLoopApi api = ApiProvider.get(app);
        Instant now = Instant.now();
        // What a push asked for is kept until done, so a retry after a failed sync, or any later sync, still
        // fetches the new lab result or model.
        boolean models = o.models || prefs.pendingModels();
        int labs = Math.max(!o.labs ? Prefs.LABS_NONE : WorkScheduler.REASON_PUSH.equals(o.reason)
                ? Prefs.LABS_FETCH_AND_NOTIFY : Prefs.LABS_FETCH, prefs.pendingLabs());
        prefs.setPending(models, labs);
        long lastFull = store.stateLong(LocalStore.STATE_FULL_SYNC_MS);
        boolean sendOnly = WorkScheduler.REASON_ACTION.equals(o.reason) && !models && labs == Prefs.LABS_NONE
                && now.toEpochMilli() - lastFull < SEND_ONLY_WITHIN.toMillis();
        try {
            if (!sendOnly) report.queued = localSteps(app, store, plan, now, Duration.ofDays(Config.REREAD_DAYS));
            long wait = prefs.apiNotBeforeMs() - System.currentTimeMillis();
            if (wait > 0) throw new Stop(WAIT, (wait + 999) / 1000);   // the API asked to wait: no call at all
            sendPushToken(app, api, token, store);
            WatchChunks.prune(app, now);
            report.sent = sendOutbox(app, api, token, store);
            if (!sendOnly) {
                plan = fetchCarePlan(app, api, token, store, plan);   // a new plan resets the schedule itself
                fetchMessagesAndRequests(app, api, token, store);
                if (models || ModelManager.due(store, now)) checkModels(app, api, token, store);
                if (labs != Prefs.LABS_NONE) fetchLabs(app, api, token, store, labs == Prefs.LABS_FETCH_AND_NOTIFY);
                prefs.setPending(false, Prefs.LABS_NONE);
                store.setState(LocalStore.STATE_FULL_SYNC_MS, Long.toString(now.toEpochMilli()));
            }
            store.prune(now);
            prefs.setLastSync(System.currentTimeMillis(), true);
            Log.i(Config.TAG, "sync ok: queued " + report.queued + ", sent " + report.sent + (sendOnly ? " (send only)" : ""));
        } catch (Stop s) {
            report.outcome = s.outcome;
            report.retryAfterSeconds = s.retryAfter;
            if (s.outcome == WAIT && s.retryAfter > 0) {
                prefs.setApiNotBefore(Math.max(prefs.apiNotBeforeMs(), System.currentTimeMillis() + s.retryAfter * 1000));
            }
            if (s.outcome == RETRY || s.outcome == WAIT) prefs.setLastSync(prefs.lastSyncMs(), false);
            Log.i(Config.TAG, "sync stopped: outcome " + s.outcome + ", sent " + report.sent);
        }
        if (report.outcome != ENDED && report.outcome != SIGNED_OUT) CareLoopApp.UNREAD.postValue(store.unreadCount());
        CareLoopApp.notifyChanged();
        if (report.outcome == ENDED || report.outcome == SIGNED_OUT) CareLoopApp.notifyEnded(app);
        return report;
    }

    /**
     * Steps 1 and 2, missed doses, and the dose schedule: everything that works with no network. The schedule
     * and its alarms are rebuilt from the saved plan here, so reminders keep going through days offline (they
     * only reach 48 hours ahead). Returns the number of new readings.
     */
    private static int localSteps(Context app, LocalStore store, CarePlan plan, Instant now, Duration lookback) {
        int queued = collectReadings(app, store, plan, now, lookback);
        // A wrist model also runs when watch movement came in since its last run.
        long watchEnd = store.stateLong(WatchChunks.STATE_LAST_END_MS);
        boolean newWatch = watchEnd > store.stateLong(WatchChunks.STATE_SCORED_END_MS);
        if (queued > 0 || newWatch) ModelScorer.score(app, plan, store, now);
        if (newWatch) store.setState(WatchChunks.STATE_SCORED_END_MS, Long.toString(watchEnd));
        Medicines.refresh(app, plan);   // first: after a time zone change, pending doses take the new zone's times
        Medicines.markMissed(app, store, now);
        // Every kind, not only doses: a force-stop clears all alarms and sends no broadcast, so the check-in and
        // appointment reminders would otherwise stay gone until the plan changes or the phone restarts.
        Alarms.rescheduleAll(app);
        return queued;
    }

    /**
     * The 15-minute local run: reads Health Connect, runs the model, and checks the safety rules, with no
     * network, so nudges and help come between hourly syncs. The next sync sends what it queued.
     */
    public static synchronized int runLocal(Context ctx) {
        Context app = ctx.getApplicationContext();
        Prefs prefs = Prefs.get(app);
        if (!prefs.isEnrolled() || prefs.isEnded() || !prefs.isOnboardingDone()) return 0;
        if (WindowGuard.isOver(app, LocalDate.now())) return 0;   // the next sync cleans up
        LocalStore store = LocalStore.get(app);
        CarePlan plan = store.carePlan();
        if (plan == null) return 0;
        int queued = localSteps(app, store, plan, Instant.now(), LOCAL_LOOKBACK);
        Log.i(Config.TAG, "local run: " + queued + " new readings");
        if (queued > 0) CareLoopApp.notifyChanged();
        return queued;
    }

    // ---- 1. Health Connect into the outbox

    private static int collectReadings(Context app, LocalStore store, CarePlan plan, Instant now, Duration lookback) {
        ZoneId zone = ZoneId.systemDefault();
        Instant windowStart = plan.monitoring.startDate.atStartOfDay(zone).toInstant();
        Instant since = now.minus(lookback);
        if (since.isBefore(windowStart)) since = windowStart;
        if (!since.isBefore(now)) return 0;
        ReadingsCollector.Result r = new ReadingsCollector(new HealthConnectGateway(app)).collect(plan.metrics(), since, now);
        List<String> ids = new ArrayList<>();
        for (Reading x : r.readings) ids.add(x.clientId);
        Set<String> known = store.knownReadingIds(ids);
        List<Reading> fresh = new ArrayList<>();
        for (Reading x : r.readings) if (!known.contains(x.clientId)) fresh.add(x);
        queueReadings(store, fresh);
        Safety.checkDeviceReadings(app, plan, fresh, now);
        Log.i(Config.TAG, "health connect: " + r.readings.size() + " read, " + fresh.size() + " new, "
                + r.notPermitted.size() + " metrics off, " + r.failedMetrics + " failed");
        return fresh.size();
    }

    /** Saves readings on the phone and queues them. Used for device and manual readings alike. */
    public static void queueReadings(LocalStore store, List<Reading> readings) {
        java.util.Map<String, org.json.JSONObject> items = new java.util.LinkedHashMap<>();
        for (Reading x : readings) items.put(x.clientId, x.toJson());
        store.saveAndQueueReadings(readings, items);
    }

    // ---- Push token (endpoint 4): after enroll and whenever Firebase gives a new one; retried each sync.

    private static void sendPushToken(Context app, CareLoopApi api, String token, LocalStore store) throws Stop {
        String fcm = store.state(PushSetup.STATE_PUSH_TOKEN_PENDING);
        if (fcm == null) return;
        try {
            api.postPushToken(token, fcm);
            store.setState(LocalStore.STATE_PUSH_TOKEN_SENT, fcm);
            // Firebase may have handed over a newer token while this one was on its way: that one still goes.
            store.clearStateIf(PushSetup.STATE_PUSH_TOKEN_PENDING, fcm);
            Log.i(Config.TAG, "push token sent");
        } catch (ApiException e) {
            fail(app, e);
        }
    }

    // ---- 3. Send the outbox

    static int sendOutbox(Context app, CareLoopApi api, String token, LocalStore store) throws Stop {
        int sent = 0;
        for (String type : Outbox.SEND_ORDER) {
            for (int call = 0; call < MAX_CALLS_PER_TYPE; call++) {
                List<LocalStore.Item> head = store.pending(type, 1);
                if (head.isEmpty()) break;
                List<LocalStore.Item> batch = store.pending(type, Outbox.batchSize(type, head.get(0).tries));
                if (batch.isEmpty()) break;
                if (Outbox.WATCH.equals(type)) {
                    int n = sendWatchChunk(app, api, token, store, batch.get(0));
                    if (n < 0) break;   // the API has no watch call yet: keep them for later
                    sent += n;
                    continue;
                }
                sent += Outbox.REQUEST.equals(type) ? sendRequest(app, api, token, store, batch.get(0))
                        : Outbox.MESSAGE.equals(type) ? sendMessage(app, api, token, store, batch.get(0))
                        : sendBatch(app, api, token, store, type, batch);
            }
        }
        return sent;
    }

    /**
     * One wrist movement chunk: the samples come from their sealed file, which is deleted once the API has them. A
     * 404 "Not Found" means the API has no watch call yet (the Backend today): the chunks wait, up to
     * WatchChunks.KEEP_UNSENT, and -1 stops this type for this sync.
     */
    private static int sendWatchChunk(Context app, CareLoopApi api, String token, LocalStore store, LocalStore.Item it)
            throws Stop {
        List<LocalStore.Item> one = java.util.Collections.singletonList(it);
        byte[] chunk = WatchChunks.read(app, it.body);
        if (chunk == null) {
            store.removeFromOutbox(one);   // its file is gone or cannot be opened
            tell(Outbox.WATCH, one, ITEM_DROPPED, "file gone");
            return 0;
        }
        try {
            api.uploadWatchChunk(token, WatchUpload.body(it.body, chunk));
            store.removeFromOutbox(one);
            WatchChunks.delete(app, it.body);
            tell(Outbox.WATCH, one, ITEM_SENT, null);
            return 1;
        } catch (JSONException | IllegalArgumentException e) {
            store.removeFromOutbox(one);
            WatchChunks.delete(app, it.body);
            Log.w(Config.TAG, "watch chunk dropped: bad shape");
            tell(Outbox.WATCH, one, ITEM_DROPPED, "bad shape");
            return 0;
        } catch (ApiException e) {
            if (e.status == 404 && ApiError.NOT_FOUND.equals(e.code)) {
                Log.w(Config.TAG, "watch chunks kept: the API has no watch call");
                tell(Outbox.WATCH, one, ITEM_KEPT, "no watch call");
                return -1;
            }
            if (e.outcome() == CallOutcome.DROP || e.outcome() == CallOutcome.SPLIT) {
                store.removeFromOutbox(one);
                WatchChunks.delete(app, it.body);
                Log.w(Config.TAG, "watch chunk dropped: " + e.brief());
                tell(Outbox.WATCH, one, ITEM_DROPPED, e.brief());
                return 0;
            }
            store.retryLater(one);
            tell(Outbox.WATCH, one, ITEM_RETRY, e.brief());
            throw stop(app, e);
        }
    }

    private static int sendBatch(Context app, CareLoopApi api, String token, LocalStore store, String type,
                                 List<LocalStore.Item> batch) throws Stop {
        JSONArray items = new JSONArray();
        for (LocalStore.Item it : batch) items.put(it.body);
        try {
            UploadResult r = api.upload(token, type, items);
            // Accepted and rejected items both leave the outbox: a rejected item will not get better by retrying.
            store.removeFromOutbox(batch);
            if (!r.rejected.isEmpty()) {
                StringBuilder codes = new StringBuilder();
                for (UploadResult.Rejection x : r.rejected) codes.append(' ').append(x.code);
                Log.w(Config.TAG, type + ": " + r.rejected.size() + " rejected:" + codes);
            }
            if (itemListener != null) {
                List<LocalStore.Item> took = new ArrayList<>(batch);
                for (UploadResult.Rejection x : r.rejected) {
                    LocalStore.Item hit = null;
                    for (LocalStore.Item it : batch) if (it.clientId.equals(x.clientId)) hit = it;
                    if (hit == null && x.clientId == null && x.index >= 0 && x.index < batch.size()) hit = batch.get(x.index);
                    if (hit != null && took.remove(hit)) tell(type, java.util.Collections.singletonList(hit), ITEM_REJECTED, x.code);
                }
                tell(type, took, ITEM_SENT, null);
            }
            return batch.size();
        } catch (ApiException e) {
            int outcome = e.outcome();
            if (outcome == CallOutcome.SPLIT && batch.size() > 1) {
                int n = 0;
                for (List<LocalStore.Item> half : Outbox.halves(batch)) n += sendBatch(app, api, token, store, type, half);
                return n;
            }
            if (outcome == CallOutcome.DROP || outcome == CallOutcome.SPLIT) {
                store.removeFromOutbox(batch);
                Log.w(Config.TAG, type + ": " + batch.size() + " dropped: " + e.brief());
                tell(type, batch, ITEM_DROPPED, e.brief());
                return 0;
            }
            store.retryLater(batch);
            tell(type, batch, ITEM_RETRY, e.brief());
            throw stop(app, e);
        }
    }

    private static int sendRequest(Context app, CareLoopApi api, String token, LocalStore store, LocalStore.Item it)
            throws Stop {
        List<LocalStore.Item> id = java.util.Collections.singletonList(it);
        try {
            PatientRequest created = api.postRequest(token, it.body);
            store.requestAccepted(it.clientId, created);
            store.removeFromOutbox(id);
            return 1;
        } catch (JSONException | IllegalArgumentException | java.time.DateTimeException e) {
            store.removeFromOutbox(id);   // stored by the API, but its answer does not parse
            return 0;
        } catch (ApiException e) {
            if (e.outcome() == CallOutcome.DROP || e.outcome() == CallOutcome.SPLIT) {
                try {
                    store.requestNotSent(it.clientId);
                } catch (JSONException ignored) {
                    // The row is shown as sending; nothing else to do.
                }
                store.removeFromOutbox(id);
                Log.w(Config.TAG, "request dropped: " + e.brief());
                return 0;
            }
            store.retryLater(id);
            throw stop(app, e);
        }
    }

    /**
     * One message the patient wrote. Sent again with the same client_id, the server keeps it once. Refused (a 422:
     * too long, or empty) it stays in the thread marked not sent, for the patient to change or take back.
     */
    private static int sendMessage(Context app, CareLoopApi api, String token, LocalStore store, LocalStore.Item it)
            throws Stop {
        List<LocalStore.Item> one = java.util.Collections.singletonList(it);
        try {
            JSONObject saved = api.postMessage(token, it.body);
            store.messageSent(it.clientId, saved);
            store.removeFromOutbox(one);
            return 1;
        } catch (ApiException e) {
            if (e.outcome() == CallOutcome.DROP || e.outcome() == CallOutcome.SPLIT) {
                store.removeFromOutbox(one);   // the local copy stays, shown as not sent
                Log.w(Config.TAG, "message not sent: " + e.brief());
                return 0;
            }
            store.retryLater(one);
            throw stop(app, e);
        }
    }

    /**
     * For the chat: sends what the patient wrote, then fetches new messages, without a full sync. Returns what
     * refreshMessages returns.
     */
    public static synchronized int sendAndRefreshMessages(Context ctx) {
        Context app = ctx.getApplicationContext();
        Prefs prefs = Prefs.get(app);
        if (!prefs.isEnrolled() || prefs.isEnded()) return NOT_ENROLLED;
        String token = PatientAuth.token(app);
        if (token == null) return PatientAuth.goneForGood(app) ? NOT_ENROLLED : RETRY;
        if (prefs.apiNotBeforeMs() <= System.currentTimeMillis()) {
            LocalStore store = LocalStore.get(app);
            CareLoopApi api = ApiProvider.get(app);
            try {
                for (int i = 0; i < MAX_CALLS_PER_TYPE; i++) {
                    List<LocalStore.Item> head = store.pending(Outbox.MESSAGE, 1);
                    if (head.isEmpty()) break;
                    sendMessage(app, api, token, store, head.get(0));
                }
            } catch (Stop s) {
                if (s.outcome == WAIT && s.retryAfter > 0) {
                    prefs.setApiNotBefore(Math.max(prefs.apiNotBeforeMs(), System.currentTimeMillis() + s.retryAfter * 1000));
                }
                if (s.outcome == ENDED || s.outcome == SIGNED_OUT) return s.outcome;
                // Offline: the message waits in the outbox; the next sync sends it.
                WorkScheduler.sendWhenOnline(app, 0);
            }
        }
        return refreshMessages(app);
    }

    // ---- 4. Care plan

    static CarePlan fetchCarePlan(Context app, CareLoopApi api, String token, LocalStore store, CarePlan before)
            throws Stop {
        try {
            CareLoopApi.Fetched f = api.getCarePlan(token, store.carePlanEtag());
            if (f.unchanged()) return before;
            // The Backend sends no ETag, so an unchanged plan comes back whole; its version (from the content) says so.
            if (before != null && CarePlan.parse(f.body).version == before.version) return before;
            store.saveCarePlan(f.body, f.etag);
            CarePlan after = store.carePlan();
            if (after == null) return before;
            if (after.monitoring.state(LocalDate.now()) == Monitoring.STATE_ENDED) {
                Cleanup.run(app, Prefs.ENDED_BY_CARE_TEAM);
                throw new Stop(ENDED, -1);
            }
            PlanApplier.apply(app, before, after);
            Log.i(Config.TAG, "care plan updated to version " + after.version);
            return after;
        } catch (JSONException | IllegalArgumentException | java.time.DateTimeException e) {
            // The parser also throws these, for a missing end_date or a time like "8:00". Nothing was saved, so
            // the plan on the phone stays, and the rest of the sync still runs.
            Log.w(Config.TAG, "care plan not saved: bad shape");
            return before;
        } catch (ApiException e) {
            fail(app, e);
            return before;
        }
    }

    // ---- 5. Messages and request statuses

    static void fetchMessagesAndRequests(Context app, CareLoopApi api, String token, LocalStore store) throws Stop {
        try {
            String after = store.state(LocalStore.STATE_NEWEST_MESSAGE_ID);
            // The first fetch after enrolling brings the history, which is not notified. A first fetch with no
            // messages leaves no newest id, so a separate mark says it happened.
            boolean first = after == null && store.state(LocalStore.STATE_MESSAGES_FETCHED) == null;
            List<Message> fresh = new ArrayList<>();
            ApiException pageFailed = null;
            try {
                for (int page = 0; page < MAX_MESSAGE_PAGES; page++) {
                    JSONObject resp = api.getMessages(token, after);
                    JSONArray items = Js.arr(resp, "messages");
                    fresh.addAll(store.saveMessages(items));
                    if (items.length() > 0) {
                        String last = Js.str(items.optJSONObject(items.length() - 1), "id");
                        if (last != null) {
                            after = last;
                            store.setState(LocalStore.STATE_NEWEST_MESSAGE_ID, last);
                        }
                    }
                    store.setState(LocalStore.STATE_MESSAGES_FETCHED, "1");
                    if (!Js.bool(resp, "has_more", false) || items.length() == 0) break;
                }
            } catch (ApiException e) {
                pageFailed = e;   // the pages already saved are past the newest id: notify them below, now or never
            }
            boolean requestMessage = false;
            if (!first) {
                for (Message m : fresh) {
                    if (Message.REQUEST_UPDATE.equals(m.type)) requestMessage = true;
                    if (Message.CHECKIN_REQUEST.equals(m.type)) CheckIns.markRequested(app);
                }
                if (fresh.size() > 3) Notifications.showMessages(app, fresh.size());
                else for (Message m : fresh) Notifications.showMessage(app, m);
            }
            if (pageFailed != null) throw pageFailed;

            List<LocalStore.RequestEntry> changed = store.mergeServerRequests(PatientRequest.parseList(api.getRequests(token)));
            if (!requestMessage) {
                for (LocalStore.RequestEntry r : changed) {
                    Notifications.showRequestUpdate(app, r.clientId, requestTitle(app, r.status),
                            app.getString(R.string.notif_request_body));
                }
            }
        } catch (JSONException | IllegalArgumentException | java.time.DateTimeException e) {
            Log.w(Config.TAG, "requests not merged: bad shape");
        } catch (ApiException e) {
            fail(app, e);
        }
    }

    static String requestTitle(Context app, String status) {
        if (PatientRequest.SCHEDULED.equals(status)) return app.getString(R.string.notif_request_scheduled);
        if (PatientRequest.CALLED_BACK.equals(status)) return app.getString(R.string.notif_request_called_back);
        if (PatientRequest.CLOSED.equals(status)) return app.getString(R.string.notif_request_closed);
        return app.getString(R.string.notif_request_updated);
    }

    // ---- 6. Model assignment

    private static void checkModels(Context app, CareLoopApi api, String token, LocalStore store) throws Stop {
        try {
            ModelManager.check(app, api, token, store);
        } catch (IllegalArgumentException | java.time.DateTimeException e) {
            Log.w(Config.TAG, "models not checked: bad shape");
        } catch (ApiException e) {
            fail(app, e);
        }
    }

    // ---- 7. Labs

    private static void fetchLabs(Context app, CareLoopApi api, String token, LocalStore store, boolean notify)
            throws Stop {
        try {
            List<String> fresh = store.replaceLabs(Js.arr(api.getLabs(token), "labs"));
            if (notify && !fresh.isEmpty()) Notifications.showLabAdded(app);
        } catch (IllegalArgumentException | java.time.DateTimeException e) {
            Log.w(Config.TAG, "labs not saved: bad shape");
        } catch (ApiException e) {
            fail(app, e);
        }
    }

    /**
     * After an enrollment_ended push: asks the API before deleting anything. Pushes can come late, so one sent
     * for an earlier enrollment must not end the one on the phone now. The API answers this token's question:
     * ENROLLMENT_ENDED runs the clean-up (in {@link #stop}), and a plan means monitoring goes on. Returns
     * OK, ENDED, SIGNED_OUT, RETRY (no answer: the next sync asks again), or WAIT.
     */
    public static synchronized int confirmEnded(Context ctx) {
        Context app = ctx.getApplicationContext();
        Prefs prefs = Prefs.get(app);
        if (!prefs.isEnrolled() || prefs.isEnded()) return NOT_ENROLLED;
        String token = PatientAuth.token(app);
        if (token == null) return PatientAuth.goneForGood(app) ? NOT_ENROLLED : RETRY;
        LocalStore store = LocalStore.get(app);
        try {
            ApiProvider.get(app).getCarePlan(token, store.carePlanEtag());
            Log.i(Config.TAG, "enrollment_ended push not confirmed: monitoring goes on");
            return OK;
        } catch (ApiException e) {
            return stop(app, e).outcome;
        }
    }

    /** For the Lab results screen: fetches the list now. Returns OK, RETRY, ENDED, or SIGNED_OUT. */
    public static synchronized int refreshLabs(Context ctx) {
        Context app = ctx.getApplicationContext();
        if (!Prefs.get(app).isEnrolled()) return NOT_ENROLLED;
        String token = PatientAuth.token(app);
        if (token == null) return PatientAuth.goneForGood(app) ? NOT_ENROLLED : RETRY;
        if (Prefs.get(app).apiNotBeforeMs() > System.currentTimeMillis()) return WAIT;   // the API asked to wait
        try {
            fetchLabs(app, ApiProvider.get(app), token, LocalStore.get(app), false);
            return OK;
        } catch (Stop s) {
            return s.outcome;
        }
    }

    /**
     * For the Messages screen while it is open: only step 5, so a care team message shows within seconds with no
     * Health Connect read, model run, or upload. The Backend sends no push, so without this a message waits for
     * the next full sync. Returns OK, NEW (OK, and a message came in), RETRY, WAIT, ENDED, or SIGNED_OUT.
     */
    public static synchronized int refreshMessages(Context ctx) {
        Context app = ctx.getApplicationContext();
        Prefs prefs = Prefs.get(app);
        if (!prefs.isEnrolled() || prefs.isEnded()) return NOT_ENROLLED;
        String token = PatientAuth.token(app);
        if (token == null) return PatientAuth.goneForGood(app) ? NOT_ENROLLED : RETRY;
        if (prefs.apiNotBeforeMs() > System.currentTimeMillis()) return WAIT;   // the API asked to wait
        LocalStore store = LocalStore.get(app);
        String before = store.state(LocalStore.STATE_NEWEST_MESSAGE_ID);
        try {
            fetchMessagesAndRequests(app, ApiProvider.get(app), token, store);
        } catch (Stop s) {
            if (s.outcome == WAIT && s.retryAfter > 0) {
                prefs.setApiNotBefore(Math.max(prefs.apiNotBeforeMs(), System.currentTimeMillis() + s.retryAfter * 1000));
            }
            return s.outcome;
        }
        if (java.util.Objects.equals(before, store.state(LocalStore.STATE_NEWEST_MESSAGE_ID))) return OK;
        CareLoopApp.UNREAD.postValue(store.unreadCount());
        return NEW;
    }

    // ---- outcomes

    /** For a fetch: a call that should not be retried as is (404, 422, ...) is logged and the sync goes on. */
    private static void fail(Context app, ApiException e) throws Stop {
        if (e.outcome() == CallOutcome.DROP) {
            Log.w(Config.TAG, "call failed: " + e.brief());
            return;
        }
        throw stop(app, e);
    }

    /** Maps a failed call to the contract's action. Clean-up runs here for 401s. */
    private static Stop stop(Context app, ApiException e) {
        switch (e.outcome()) {
            case CallOutcome.ENDED:
                Cleanup.run(app, Prefs.ENDED_BY_CARE_TEAM);
                return new Stop(ENDED, -1);
            case CallOutcome.ENROLL_AGAIN:
                Cleanup.run(app, Prefs.ENDED_SIGNED_OUT);
                return new Stop(SIGNED_OUT, -1);
            case CallOutcome.WAIT:
                return new Stop(WAIT, e.retryAfterSeconds < 0 ? 60 : e.retryAfterSeconds);
            case CallOutcome.RETRY:
                return new Stop(RETRY, -1);
            default:
                Log.w(Config.TAG, "call failed: " + e.brief());
                return new Stop(RETRY, -1);
        }
    }
}
