package com.careloop.patient.sync;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.careloop.patient.Config;
import com.careloop.patient.Prefs;
import com.careloop.patient.core.plan.CarePlan;
import com.careloop.patient.core.reading.ClientIds;
import com.careloop.patient.core.reading.Metric;
import com.careloop.patient.core.reading.Reading;
import com.careloop.patient.core.sync.Outbox;
import com.careloop.patient.crypto.TokenStore;
import com.careloop.patient.data.AppDatabase;
import com.careloop.patient.data.LocalStore;
import com.careloop.patient.net.ApiProvider;
import com.careloop.patient.net.FakeServer;
import com.careloop.patient.privacy.Cleanup;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Collections;

/**
 * The sync engine with the demo server, on a device: the outbox survives a failed sync and is then sent
 * once; the end of monitoring deletes everything; and nothing private is stored in plain text. Each test
 * enrolls a fresh demo patient the way onboarding does.
 */
@RunWith(AndroidJUnit4.class)
public class SyncFlowTest {
    private Context app;
    private FakeServer fake;

    @Before public void enroll() throws Exception {
        app = InstrumentationRegistry.getInstrumentation().getTargetContext().getApplicationContext();
        Cleanup.run(app, Prefs.FORGOT_CODE);   // start from nothing
        fake = ApiProvider.fake(app);
        fake.setOffline(false);
        fake.setServerErrors(false);
        CarePlan plan = Enrollment.run(app, "DEMO-CARE");   // signs in, enrolls, saves the plan
        Prefs.get(app).setOnboardingDone(true);
    }

    @After public void tearDown() {
        fake.setOffline(false);
        fake.setServerErrors(false);
        Cleanup.run(app, Prefs.FORGOT_CODE);
    }

    private static Reading glucose(double mgDl) {
        return Reading.point(ClientIds.random(), Metric.BLOOD_GLUCOSE, Instant.now(), mgDl, "after_meal", null,
                Reading.ENTRY_MANUAL);
    }

    // The device's Health Connect may hold other readings the sync also queues, so these tests follow their own
    // reading by client_id rather than counting everything.

    @Test public void theOutboxSurvivesAFailedSyncAndIsSentOnce() {
        LocalStore store = LocalStore.get(app);
        Reading mine = glucose(150);
        SyncEngine.queueReadings(store, Collections.singletonList(mine));
        fake.setOffline(true);
        SyncEngine.Report r = SyncEngine.run(app, new SyncEngine.Options());
        assertEquals(SyncEngine.RETRY, r.outcome);
        assertTrue(store.dao().outboxIds(Outbox.READING).contains(mine.clientId));
        fake.setOffline(false);
        r = SyncEngine.run(app, new SyncEngine.Options());
        assertEquals(SyncEngine.OK, r.outcome);
        assertEquals(0, store.outboxCount());
        int received = fake.receivedCounts().get(Outbox.READING);
        // Sending again changes nothing: the item left the outbox, and the server keeps each client_id once.
        assertEquals(SyncEngine.OK, SyncEngine.run(app, new SyncEngine.Options()).outcome);
        assertEquals(received, (int) fake.receivedCounts().get(Outbox.READING));
    }

    @Test public void serverErrorsKeepTheOutbox() {
        LocalStore store = LocalStore.get(app);
        Reading mine = glucose(150);
        SyncEngine.queueReadings(store, Collections.singletonList(mine));
        fake.setServerErrors(true);
        assertEquals(SyncEngine.RETRY, SyncEngine.run(app, new SyncEngine.Options()).outcome);
        assertTrue(store.dao().outboxIds(Outbox.READING).contains(mine.clientId));
    }

    @Test public void theEndOfMonitoringDeletesEverything() {
        assertTrue(fake.simulate(FakeServer.SIM_END));   // the care team ends it: the old token gets ENROLLMENT_ENDED
        SyncEngine.Report r = SyncEngine.run(app, new SyncEngine.Options());
        assertEquals(SyncEngine.ENDED, r.outcome);
        Prefs p = Prefs.get(app);
        assertTrue(p.isEnded());
        assertEquals(Prefs.ENDED_BY_CARE_TEAM, p.endedReason());
        assertNull(TokenStore.get(app));
        assertFalse(app.getDatabasePath(Config.DB_NAME).exists());
    }

    /** The database holds the plan, readings, and messages, but no name or value can be read from its files. */
    @Test public void nothingPrivateIsStoredInPlainText() throws IOException {
        LocalStore store = LocalStore.get(app);
        SyncEngine.queueReadings(store, Collections.singletonList(glucose(187)));
        assertNotNull(store.carePlan());
        AppDatabase.get(app).getOpenHelper().getWritableDatabase().query("PRAGMA wal_checkpoint(FULL)").close();
        StringBuilder raw = new StringBuilder();
        File dir = app.getDatabasePath(Config.DB_NAME).getParentFile();
        File[] files = dir == null ? null : dir.listFiles();
        assertNotNull(files);
        for (File f : files) {
            if (!f.getName().startsWith(Config.DB_NAME)) continue;
            byte[] b = new byte[(int) f.length()];
            try (FileInputStream in = new FileInputStream(f)) {
                int n = 0;
                while (n < b.length) {
                    int k = in.read(b, n, b.length - n);
                    if (k < 0) break;
                    n += k;
                }
            }
            raw.append(new String(b, StandardCharsets.ISO_8859_1));
        }
        String all = raw.toString();
        assertTrue("the database was read", all.length() > 0);
        for (String secret : new String[] {"Ayush", "Metformin", "Priya Raman", "(617) 555", "\"value\":187", "after_meal",
                "Welcome to CareLoop"}) {
            assertFalse("found in plain text: " + secret, all.contains(secret));
        }
    }

    /** A new patient has no messages, so the first fetch leaves no newest id. The first real message still notifies. */
    @Test public void theFirstMessageAfterAnEmptyStartNotifies() throws Exception {
        InstrumentationRegistry.getInstrumentation().getUiAutomation()
                .grantRuntimePermission(app.getPackageName(), android.Manifest.permission.POST_NOTIFICATIONS);
        android.app.NotificationManager nm = app.getSystemService(android.app.NotificationManager.class);
        // Only the message step, with a demo server of its own, and holding the sync lock so a background sync
        // left over from another test cannot fetch messages into the same store meanwhile.
        String file = "first_message_server.json";
        new java.io.File(app.getFilesDir(), file).delete();
        FakeServer server = new FakeServer(app, file);
        // The demo server greets a new patient with a message; a real one may not. The first messages call
        // answers with none, as a real server would for a brand new patient.
        boolean[] answeredEmpty = {false};
        com.careloop.patient.net.CareLoopApi api = new com.careloop.patient.net.CareLoopApi(r -> {
            if (!answeredEmpty[0] && "GET".equals(r.method) && r.path.startsWith("/v1/me/messages")) {
                answeredEmpty[0] = true;
                return new com.careloop.patient.net.Transport.Response(200, new java.util.HashMap<>(),
                        "{\"messages\":[],\"has_more\":false}".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }
            return server.send(r);
        }, "1.0.0");
        String token = server.signInAnonymously();
        api.enroll(token, "DEMO-CARE");
        LocalStore store = LocalStore.get(app);
        boolean shown = false;
        synchronized (SyncEngine.class) {
            store.setState(LocalStore.STATE_NEWEST_MESSAGE_ID, null);
            store.setState(LocalStore.STATE_MESSAGES_FETCHED, null);
            nm.cancelAll();
            SyncEngine.fetchMessagesAndRequests(app, api, token, store);   // the first fetch: none yet
            assertNull(store.state(LocalStore.STATE_NEWEST_MESSAGE_ID));
            assertTrue(server.simulate(FakeServer.SIM_MESSAGE));
            SyncEngine.fetchMessagesAndRequests(app, api, token, store);
            long until = android.os.SystemClock.uptimeMillis() + 5000;
            while (!shown && android.os.SystemClock.uptimeMillis() < until) {
                for (android.service.notification.StatusBarNotification n : nm.getActiveNotifications()) {
                    int id = n.getId();
                    if (id >= com.careloop.patient.Config.NOTIF_MESSAGE_BASE
                            && id < com.careloop.patient.Config.NOTIF_MESSAGE_BASE + 1000) shown = true;
                }
                if (!shown) android.os.SystemClock.sleep(100);
            }
        }
        new java.io.File(app.getFilesDir(), file).delete();
        assertTrue("the first message was saved without a notification", shown);
    }

    /** A plan the parser rejects (here a dose time "8:00") keeps the plan on the phone and does not stop the sync. */
    @Test public void aPlanThatDoesNotParseKeepsTheOldOne() throws Exception {
        String file = "bad_plan_server.json";
        new java.io.File(app.getFilesDir(), file).delete();
        FakeServer server = new FakeServer(app, file);
        com.careloop.patient.net.CareLoopApi api = new com.careloop.patient.net.CareLoopApi(r -> {
            com.careloop.patient.net.Transport.Response resp = server.send(r);
            if (!r.path.startsWith("/v1/me/care-plan") || resp.status != 200) return resp;
            String body = new String(resp.body, java.nio.charset.StandardCharsets.UTF_8).replace("\"08:00\"", "\"8:00\"");
            return new com.careloop.patient.net.Transport.Response(200, resp.headers,
                    body.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }, "1.0.0");
        String token = server.signInAnonymously();
        api.enroll(token, "DEMO-CARE");
        LocalStore store = LocalStore.get(app);
        CarePlan before = store.carePlan();
        assertTrue(before == SyncEngine.fetchCarePlan(app, api, token, store, before));
        assertEquals(before.version, store.carePlan().version);
        new java.io.File(app.getFilesDir(), file).delete();
    }

    /**
     * Taken is on its way when the patient taps Skip: Skip stays queued (the row changed while it was sent), then
     * leaves the outbox without a call, because the Backend stores taken doses only. The server keeps taken and
     * the phone keeps skipped, until the Backend can store a dose's status.
     */
    @Test public void aSkipMadeWhileTakenIsOnItsWayStaysOnThePhone() throws Exception {
        String file = "in_flight_server.json";
        new java.io.File(app.getFilesDir(), file).delete();
        FakeServer server = new FakeServer(app, file);
        String[] tapSkipOn = {null};
        com.careloop.patient.net.CareLoopApi api = new com.careloop.patient.net.CareLoopApi(r -> {
            String id = tapSkipOn[0];
            if (id != null && "POST".equals(r.method) && r.path.startsWith("/v1/me/doses")) {
                tapSkipOn[0] = null;
                com.careloop.patient.meds.Medicines.mark(app, id, com.careloop.patient.core.dose.Dose.SKIPPED);
            }
            return server.send(r);
        }, "1.0.0");
        String token = server.signInAnonymously();
        api.enroll(token, "DEMO-CARE");
        LocalStore store = LocalStore.get(app);
        // This server's patient has its own medicine ids, and the Backend takes doses of its own medicines only.
        store.saveCarePlan(api.getCarePlan(token, null).body, null);
        com.careloop.patient.meds.Medicines.refresh(app, store.carePlan());
        LocalStore.DoseEntry dose = null;
        for (LocalStore.DoseEntry e : store.doses(Instant.now(), Instant.now().plus(java.time.Duration.ofDays(2)))) {
            if (e.isPending()) { dose = e; break; }
        }
        assertTrue(dose != null);
        String id = dose.dose.clientId();
        synchronized (SyncEngine.class) {
            com.careloop.patient.meds.Medicines.mark(app, id, com.careloop.patient.core.dose.Dose.TAKEN);
            tapSkipOn[0] = id;
            SyncEngine.sendOutbox(app, api, token, store);
        }
        new java.io.File(app.getFilesDir(), file).delete();
        assertEquals("taken", server.doseStatus(id));
        assertTrue(store.pending(com.careloop.patient.core.sync.Outbox.DOSE, 500).isEmpty());
    }

    /** After a 429 with Retry-After, no trigger calls the API before that time; the outbox waits. */
    @Test public void nothingCallsTheApiBeforeRetryAfter() {
        LocalStore store = LocalStore.get(app);
        Reading r = glucose(140);
        SyncEngine.queueReadings(store, Collections.singletonList(r));
        Prefs.get(app).setApiNotBefore(System.currentTimeMillis() + 600_000);
        SyncEngine.Report report = SyncEngine.run(app, new SyncEngine.Options());
        assertEquals(SyncEngine.WAIT, report.outcome);
        assertTrue(report.retryAfterSeconds > 500);
        assertTrue(waiting(store, r.clientId));
        assertEquals(SyncEngine.WAIT, SyncEngine.refreshLabs(app));

        Prefs.get(app).setApiNotBefore(0);
        assertEquals(SyncEngine.OK, SyncEngine.run(app, new SyncEngine.Options()).outcome);
        assertFalse(waiting(store, r.clientId));
    }

    /** The Messages screen's refresh: a new message says NEW once, then OK; it calls nothing while told to wait. */
    @Test public void refreshMessagesBringsANewMessageAndRespectsRetryAfter() {
        LocalStore store = LocalStore.get(app);
        assertEquals(SyncEngine.OK, SyncEngine.run(app, new SyncEngine.Options()).outcome);   // the history
        int before = store.messages().size();
        assertTrue(fake.simulate(FakeServer.SIM_MESSAGE));
        assertEquals(SyncEngine.NEW, SyncEngine.refreshMessages(app));
        assertEquals(before + 1, store.messages().size());
        assertEquals(SyncEngine.OK, SyncEngine.refreshMessages(app));

        Prefs.get(app).setApiNotBefore(System.currentTimeMillis() + 600_000);
        assertTrue(fake.simulate(FakeServer.SIM_MESSAGE));
        assertEquals(SyncEngine.WAIT, SyncEngine.refreshMessages(app));
        assertEquals(before + 1, store.messages().size());
        Prefs.get(app).setApiNotBefore(0);
    }

    private static boolean waiting(LocalStore store, String clientId) {
        for (LocalStore.Item it : store.pending(com.careloop.patient.core.sync.Outbox.READING, 5000)) {
            if (it.clientId.equals(clientId)) return true;
        }
        return false;
    }

    /** A lab_added push whose sync fails is still fetched by the next sync, whatever starts it. */
    @Test public void aPushFetchSurvivesAFailedSync() {
        LocalStore store = LocalStore.get(app);
        assertTrue(fake.simulate(FakeServer.SIM_LAB));
        fake.setOffline(true);
        SyncEngine.Options push = new SyncEngine.Options();
        push.reason = WorkScheduler.REASON_PUSH;
        push.labs = true;
        assertEquals(SyncEngine.RETRY, SyncEngine.run(app, push).outcome);
        assertEquals(Prefs.LABS_FETCH_AND_NOTIFY, Prefs.get(app).pendingLabs());
        int before = store.labs().size();

        fake.setOffline(false);
        SyncEngine.Options retry = new SyncEngine.Options();
        retry.reason = WorkScheduler.REASON_ACTION;   // the retry job: no labs flag of its own
        assertEquals(SyncEngine.OK, SyncEngine.run(app, retry).outcome);
        assertTrue(store.labs().size() > before);
        assertEquals(Prefs.LABS_NONE, Prefs.get(app).pendingLabs());
    }

    /** Only a token that can never be read again signs the patient out; one failed read does not. */
    @Test public void aMissingTokenIsGoneForGoodOnlyWhenNoneIsSaved() {
        assertFalse(TokenStore.goneForGood(app));   // saved, and the key is there
        TokenStore.clear(app);
        assertTrue(TokenStore.goneForGood(app));
    }

    /** A newer push token saved while the old one was on its way is not cleared after the send. */
    @Test public void aNewerPushTokenStaysPending() {
        LocalStore store = LocalStore.get(app);
        String key = com.careloop.patient.push.PushSetup.STATE_PUSH_TOKEN_PENDING;
        store.setState(key, "newer");
        store.clearStateIf(key, "older");
        assertEquals("newer", store.state(key));
        store.clearStateIf(key, "newer");
        assertNull(store.state(key));
    }

    /** A late enrollment_ended push for an earlier enrollment does not end this one; a real end does. */
    @Test public void anEndedPushIsCheckedWithTheApiFirst() {
        assertEquals(SyncEngine.OK, SyncEngine.confirmEnded(app));   // this token's monitoring goes on
        assertTrue(Prefs.get(app).isEnrolled());
        assertFalse(Prefs.get(app).isEnded());

        assertTrue(fake.simulate(FakeServer.SIM_END));
        int outcome = SyncEngine.confirmEnded(app);   // the demo's own push may have asked already
        assertTrue(outcome == SyncEngine.ENDED || outcome == SyncEngine.NOT_ENROLLED);
        assertTrue(Prefs.get(app).isEnded());
    }

    /** Work that reaches the store after the end (a reading saved as Stop sharing runs) is dropped, no crash. */
    @Test public void nothingIsSavedAfterTheEnd() throws Exception {
        Cleanup.run(app, Prefs.ENDED_BY_CARE_TEAM);
        java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
        com.careloop.patient.CareLoopApp.io(() -> {
            try {
                com.careloop.patient.readings.ManualReadings.save(app, glucose(140));
            } finally {
                done.countDown();
            }
        });
        assertTrue(done.await(5, java.util.concurrent.TimeUnit.SECONDS));
        try {
            LocalStore.get(app).carePlan();
            org.junit.Assert.fail("the store opened after the end");
        } catch (com.careloop.patient.crypto.VaultShreddedException expected) {
            // nothing may be kept after the end
        }
        assertFalse(app.getDatabasePath(Config.DB_NAME).exists());
    }

    /** A process that dies between saving a reading and queueing it leaves neither, so the next read finds it. */
    @Test public void aReadingIsSavedAndQueuedTogetherOrNotAtAll() {
        LocalStore store = LocalStore.get(app);
        Reading r = glucose(150);
        java.util.Map<String, org.json.JSONObject> dies = new java.util.LinkedHashMap<String, org.json.JSONObject>() {
            @Override public java.util.Set<java.util.Map.Entry<String, org.json.JSONObject>> entrySet() {
                throw new IllegalStateException("the process dies between the two writes");
            }
        };
        dies.put(r.clientId, r.toJson());
        try {
            store.saveAndQueueReadings(Collections.singletonList(r), dies);
            org.junit.Assert.fail("the second write should have failed");
        } catch (IllegalStateException expected) {
            // as if the process died here
        }
        assertTrue(store.knownReadingIds(Collections.singletonList(r.clientId)).isEmpty());   // read again next time
        assertFalse(waiting(store, r.clientId));
    }

    /** A token that cannot be read once, with the vault key still there, does not sign the patient out. */
    @Test public void aTokenThatCannotBeReadOnceDoesNotSignOut() {
        byte[] garbage = new byte[64];
        new java.security.SecureRandom().nextBytes(garbage);
        app.getSharedPreferences("careloop_token", Context.MODE_PRIVATE).edit()
                .putString("token_ct", android.util.Base64.encodeToString(garbage, android.util.Base64.NO_WRAP)).commit();
        assertNull(TokenStore.get(app));
        assertFalse(TokenStore.goneForGood(app));
        assertEquals(SyncEngine.RETRY, SyncEngine.run(app, new SyncEngine.Options()).outcome);
        assertTrue(Prefs.get(app).isEnrolled());
        assertFalse(Prefs.get(app).isEnded());
        assertTrue(app.getDatabasePath(Config.DB_NAME).exists());
    }
}
