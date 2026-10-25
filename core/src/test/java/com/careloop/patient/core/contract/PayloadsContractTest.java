package com.careloop.patient.core.contract;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.careloop.patient.core.api.ApiError;
import com.careloop.patient.core.api.Bodies;
import com.careloop.patient.core.api.LabResult;
import com.careloop.patient.core.api.Message;
import com.careloop.patient.core.api.PatientRequest;
import com.careloop.patient.core.api.Push;
import com.careloop.patient.core.api.UploadResult;
import com.careloop.patient.core.json.Js;
import com.careloop.patient.core.plan.Patient;

import org.junit.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Endpoints 3, 4, 5 (response), 8 to 11, 13, the error body, and the push payload. */
public class PayloadsContractTest {

    @Test public void profilePatchMatchesContract() throws Exception {
        Fixtures.assertSameJson(Fixtures.load("profile_request.json"), Bodies.profile(null, "(617) 555-0199", null));
        Patient p = Patient.parse(Fixtures.load("profile_response.json").getJSONObject("patient"));
        assertEquals("(617) 555-0199", p.phone);
        assertEquals(8, Fixtures.load("profile_response.json").getInt("version"));
    }

    @Test(expected = IllegalArgumentException.class)
    public void emptyProfilePatchIsRefused() throws Exception {
        Bodies.profile(null, null, null);
    }

    @Test public void pushTokenMatchesBackend() throws Exception {
        Fixtures.assertSameJson(Fixtures.load("push_token_request.json"), Bodies.pushToken("dX3...long-fcm-token"));
    }

    @Test public void stopSharingMatchesContract() throws Exception {
        Fixtures.assertSameJson(Fixtures.load("stop_sharing_request.json"), Bodies.stopSharing());
    }

    @Test public void uploadResult() {
        UploadResult r = UploadResult.parse(Fixtures.load("upload_response.json"));
        assertEquals(4, r.accepted);
        assertEquals(1, r.rejected.size());
        assertEquals(4, r.rejected.get(0).index);
        assertEquals("e81b...uuid", r.rejected.get(0).clientId);
        assertEquals("OUT_OF_RANGE", r.rejected.get(0).code);
    }

    @Test public void messagesPage() {
        Message.Page page = Message.Page.parse(Fixtures.load("messages_response.json"));
        assertFalse(page.hasMore);
        assertEquals(2, page.messages.size());
        Message nudge = page.messages.get(0);
        assertEquals("msg_121", nudge.id);
        assertEquals(Message.NUDGE, nudge.type);
        assertEquals("checkin", nudge.open);
        assertEquals(Instant.parse("2026-11-14T19:10:00Z"), nudge.createdAt);
        assertNull(page.messages.get(1).open);
        assertEquals(Message.REVIEW, page.messages.get(1).type);
    }

    @Test public void requestCreateMatchesContract() throws Exception {
        List<Instant> times = Arrays.asList(Instant.parse("2026-11-15T14:00:00Z"), Instant.parse("2026-11-15T19:00:00Z"));
        Fixtures.assertSameJson(Fixtures.load("request_create.json"), PatientRequest.createBody("5b6c...uuid",
                PatientRequest.URGENT_APPOINTMENT, "Sugar above 300 twice today and I feel dizzy", times));
    }

    @Test public void requestCreatedAndList() {
        PatientRequest created = PatientRequest.parse(Fixtures.load("request_created.json"));
        assertEquals("req_88", created.requestId);
        assertEquals(PatientRequest.OPEN, created.status);
        PatientRequest r = PatientRequest.parseList(Fixtures.load("requests_response.json")).get(0);
        assertEquals(PatientRequest.SCHEDULED, r.status);
        assertEquals("apt_32", r.appointmentId);
        assertEquals(Instant.parse("2026-11-15T13:20:00Z"), r.updatedAt);
        assertEquals("Booked for tomorrow 10:30 by phone", r.note);
    }

    @Test(expected = IllegalArgumentException.class)
    public void requestReasonOver500IsRefused() throws Exception {
        char[] c = new char[501];
        Arrays.fill(c, 'a');
        PatientRequest.createBody("x", PatientRequest.CALL_BACK, new String(c), Collections.<Instant>emptyList());
    }

    @Test(expected = IllegalArgumentException.class)
    public void moreThanThreePreferredTimesAreRefused() throws Exception {
        Instant t = Instant.parse("2026-11-15T14:00:00Z");
        PatientRequest.createBody("x", PatientRequest.APPOINTMENT, "Follow up", Arrays.asList(t, t, t, t));
    }

    @Test public void labs() {
        LabResult l = LabResult.parseList(Fixtures.load("labs_response.json")).get(0);
        assertEquals("lab_14", l.id);
        assertEquals("HbA1c", l.testName);
        assertEquals(7.9, l.value, 1e-9);
        assertEquals("4.0 to 5.6", l.referenceRange);
        assertEquals("high", l.flag);
        assertEquals(LocalDate.of(2026, 11, 10), l.collectedOn);
        assertTrue(l.hasFile);
    }

    @Test public void errorBody() {
        ApiError e = ApiError.parse(Fixtures.load("error_response.json"));
        assertEquals(ApiError.INVALID_CODE, e.code);
        assertNull(ApiError.parse(new org.json.JSONObject()).code);
    }

    @Test public void pushPayload() throws Exception {
        assertTrue(Push.isKnown(Fixtures.load("push_care_plan_changed.json").getString("type")));
        assertFalse(Push.isKnown("readings_please"));
    }

    @Test public void instantsAreUtcWholeSeconds() {
        assertEquals("2026-11-14T13:05:00Z", Js.iso(Instant.parse("2026-11-14T13:05:00.789Z")));
        assertEquals(Instant.parse("2026-10-05T14:30:00Z"), Js.instant("2026-10-05T10:30:00-04:00"));
    }
}
