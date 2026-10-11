package com.careloop.patient.net;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.content.Context;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.careloop.patient.core.api.ApiError;
import com.careloop.patient.core.api.Bodies;
import com.careloop.patient.core.api.PatientRequest;
import com.careloop.patient.core.api.UploadResult;
import com.careloop.patient.core.json.Js;
import com.careloop.patient.core.model.ModelAssignment;
import com.careloop.patient.core.model.ModelChecks;
import com.careloop.patient.core.reading.ClientIds;
import com.careloop.patient.core.reading.Metric;
import com.careloop.patient.core.reading.Reading;
import com.careloop.patient.core.sync.CallOutcome;
import com.careloop.patient.core.sync.Outbox;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The app's API client against the demo server, end to end on a device: every call carries the contract
 * headers, and statuses, error codes, ETags, and reject codes come back as the contract says. Runs with its
 * own server state file, so the demo patient on the device is not touched.
 */
@RunWith(AndroidJUnit4.class)
public class ApiContractTest {
    private static final String STATE = "fake_server_test.json";

    private Context ctx;
    private final List<Transport.Request> sent = new ArrayList<>();
    private CareLoopApi api;

    @Before public void setUp() {
        ctx = InstrumentationRegistry.getInstrumentation().getTargetContext();
        new File(ctx.getFilesDir(), STATE).delete();
        FakeServer server = new FakeServer(ctx, STATE);
        api = new CareLoopApi(r -> {
            sent.add(r);
            return server.send(r);
        }, "1.0.0");
    }

    @After public void tearDown() {
        new File(ctx.getFilesDir(), STATE).delete();
    }

    private String enroll() throws Exception {
        return api.enroll("  demo-care ").patientToken;   // trimmed and uppercased by the client
    }

    private static int outcome(ApiException e) { return e.outcome(); }

    @Test public void everyCallCarriesTheContractHeaders() throws Exception {
        String token = enroll();
        api.getCarePlan(token, null);
        api.upload(token, Outbox.DOSE, new JSONArray());
        for (Transport.Request r : sent) {
            assertEquals("1.0.0", r.header("X-App-Version"));
            assertNotNull(r.header("X-Time-Zone"));
            if (r.body != null) assertEquals("application/json", r.header("Content-Type"));
            if (!r.path.equals("/v1/enroll")) assertEquals("Bearer " + token, r.header("Authorization"));
            assertTrue(r.path.equals("/v1/enroll") || r.path.startsWith("/v1/me/"));
        }
        assertNull("enroll sends no token", sent.get(0).header("Authorization"));
    }

    @Test public void wrongCodeIs404InvalidCode() {
        try {
            api.enroll("NOPE-0000");
            fail();
        } catch (ApiException e) {
            assertEquals(404, e.status);
            assertEquals(ApiError.INVALID_CODE, e.code);
            assertEquals(CallOutcome.DROP, outcome(e));
        }
    }

    @Test public void carePlanAnswers304ForTheSameEtag() throws Exception {
        String token = enroll();
        CareLoopApi.Fetched first = api.getCarePlan(token, null);
        assertFalse(first.unchanged());
        assertNotNull(first.etag);
        CareLoopApi.Fetched again = api.getCarePlan(token, first.etag);
        assertTrue(again.unchanged());
        assertEquals(first.etag, sent.get(sent.size() - 1).header("If-None-Match"));
    }

    @Test public void readingsArePartlyAcceptedWithRejectCodes() throws Exception {
        String token = enroll();
        Instant now = Instant.now();
        JSONArray items = new JSONArray();
        items.put(Reading.point(ClientIds.random(), Metric.BLOOD_GLUCOSE, now, 140, "after_meal", null, Reading.ENTRY_MANUAL).toJson());
        items.put(Reading.point(ClientIds.random(), Metric.BLOOD_GLUCOSE, now, 900, null, null, Reading.ENTRY_MANUAL).toJson());
        items.put(Reading.point(ClientIds.random(), Metric.WEIGHT, now.plus(Duration.ofHours(1)), 80, null, null, Reading.ENTRY_MANUAL).toJson());
        items.put(Reading.point(ClientIds.random(), Metric.WEIGHT, now.minus(Duration.ofDays(30)), 80, null, null, Reading.ENTRY_MANUAL).toJson());
        JSONObject badUnit = Reading.point(ClientIds.random(), Metric.WEIGHT, now, 80, null, null, Reading.ENTRY_MANUAL).toJson();
        badUnit.put("unit", "lb");
        items.put(badUnit);
        UploadResult r = api.upload(token, Outbox.READING, items);
        assertEquals(1, r.accepted);
        assertEquals(4, r.rejected.size());
        assertEquals("OUT_OF_RANGE", r.rejected.get(0).code);
        assertEquals("FUTURE_TIME", r.rejected.get(1).code);
        assertEquals("OUTSIDE_WINDOW", r.rejected.get(2).code);
        assertEquals("BAD_UNIT", r.rejected.get(3).code);
        assertEquals(1, r.rejected.get(0).index);
    }

    @Test public void moreThan500ReadingsIs413() throws Exception {
        String token = enroll();
        JSONArray items = new JSONArray();
        for (int i = 0; i < 501; i++) {
            items.put(Reading.point(ClientIds.random(), Metric.WEIGHT, Instant.now(), 80, null, null, Reading.ENTRY_MANUAL).toJson());
        }
        try {
            api.upload(token, Outbox.READING, items);
            fail();
        } catch (ApiException e) {
            assertEquals(413, e.status);
            assertEquals(CallOutcome.SPLIT, outcome(e));
        }
    }

    @Test public void theSameRequestTwiceGetsTheSameId() throws Exception {
        String token = enroll();
        String cid = ClientIds.random();
        JSONObject body = PatientRequest.createBody(cid, PatientRequest.CALL_BACK, "Question about my dose", Collections.emptyList());
        PatientRequest a = api.postRequest(token, body);
        PatientRequest b = api.postRequest(token, body);
        assertEquals(a.requestId, b.requestId);
        assertEquals(PatientRequest.OPEN, a.status);
        assertEquals(1, PatientRequest.parseList(api.getRequests(token)).size());
    }

    @Test public void profileRefusesFieldsTheCareTeamOwns() throws Exception {
        String token = enroll();
        JSONObject ok = api.patchProfile(token, Bodies.profile(null, "(617) 555-0199", null));
        assertEquals("(617) 555-0199", Js.str(Js.obj(ok, "patient"), "phone"));
        try {
            api.patchProfile(token, new JSONObject().put("first_name", "Someone"));
            fail();
        } catch (ApiException e) {
            assertEquals(422, e.status);
            assertEquals(ApiError.VALIDATION_FAILED, e.code);
        }
    }

    @Test public void noTokenIsUnauthorizedAndStopSharingEndsTheOldToken() throws Exception {
        try {
            api.getCarePlan("not-a-token", null);
            fail();
        } catch (ApiException e) {
            assertEquals(401, e.status);
            assertEquals(CallOutcome.ENROLL_AGAIN, outcome(e));
        }
        String token = enroll();
        api.stopSharing(token);
        try {
            api.getCarePlan(token, null);
            fail();
        } catch (ApiException e) {
            assertEquals(401, e.status);
            assertEquals(ApiError.ENROLLMENT_ENDED, e.code);
            assertEquals(CallOutcome.ENDED, outcome(e));
        }
    }

    @Test public void theAssignedModelFileMatchesItsSha256() throws Exception {
        String token = enroll();
        CareLoopApi.Fetched f = api.getModels(token, null);
        List<ModelAssignment> models = ModelAssignment.parseList(f.body);
        assertEquals(1, models.size());
        ModelAssignment a = models.get(0);
        assertTrue(api.getModels(token, f.etag).unchanged());
        File out = new File(ctx.getCacheDir(), "test_model.tflite");
        try {
            String header = api.downloadModelFile(token, a.file, out);
            assertEquals(a.sizeBytes, out.length());
            try (InputStream in = new FileInputStream(out)) {
                String sha = ModelChecks.sha256Hex(in);
                assertEquals(a.sha256, sha);
                assertEquals(header, sha);
            }
        } finally {
            out.delete();
        }
    }

    @Test public void messagesPageWithAfter() throws Exception {
        String token = enroll();
        JSONObject first = api.getMessages(token, null);
        JSONArray all = first.getJSONArray("messages");
        assertTrue(all.length() >= 1);
        assertFalse(first.getBoolean("has_more"));
        String newest = all.getJSONObject(all.length() - 1).getString("id");
        assertEquals(0, api.getMessages(token, newest).getJSONArray("messages").length());
        assertEquals("/v1/me/messages?after=" + newest, sent.get(sent.size() - 1).path);
    }

    @Test public void labsListAndFiles() throws Exception {
        String token = enroll();
        List<com.careloop.patient.core.api.LabResult> labs =
                com.careloop.patient.core.api.LabResult.parseList(api.getLabs(token));
        assertFalse(labs.isEmpty());
        File out = new File(ctx.getCacheDir(), "test_lab.pdf");
        try {
            for (com.careloop.patient.core.api.LabResult l : labs) {
                if (l.hasFile) {
                    api.downloadLabFile(token, l.id, out);
                    byte[] head = new byte[4];
                    try (InputStream in = new FileInputStream(out)) {
                        assertEquals(4, in.read(head));
                    }
                    assertEquals("%PDF", new String(head, java.nio.charset.StandardCharsets.US_ASCII));
                } else {
                    try {
                        api.downloadLabFile(token, l.id, out);
                        fail("a lab with no file is 404");
                    } catch (ApiException e) {
                        assertEquals(404, e.status);
                        assertEquals(ApiError.NOT_FOUND, e.code);
                    }
                }
            }
        } finally {
            out.delete();
        }
    }

    @Test public void networkFailureIsRetried() {
        CareLoopApi offline = new CareLoopApi(r -> { throw new IOException("no network"); }, "1.0.0");
        try {
            offline.enroll("DEMO-CARE");
            fail();
        } catch (ApiException e) {
            assertEquals(ApiException.NO_RESPONSE, e.status);
            assertEquals(CallOutcome.RETRY, outcome(e));
        }
    }
}
