package com.careloop.patient.core.contract;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.careloop.patient.core.api.ApiError;
import com.careloop.patient.core.api.UploadResult;
import com.careloop.patient.core.api.Uploads;
import com.careloop.patient.core.dose.Dose;
import com.careloop.patient.core.dose.PrescriptionChange;
import com.careloop.patient.core.json.Js;
import com.careloop.patient.core.plan.BackendPlan;
import com.careloop.patient.core.plan.CarePlan;
import com.careloop.patient.core.plan.Medicine;
import com.careloop.patient.core.sync.CallOutcome;
import com.careloop.patient.core.sync.Outbox;
import com.careloop.patient.core.watch.WatchConfig;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Arrays;

/** The Backend's shapes (branch dhruv): the care plan it sends, what the app sends it, and its errors. */
public class BackendContractTest {
    private static final ZoneId NY = ZoneId.of("America/New_York");
    private static final Instant NOW = Instant.parse("2026-11-14T15:00:00Z");

    private static CarePlan plan(JSONObject backend) throws Exception {
        return CarePlan.parse(BackendPlan.toAppShape(backend, NY, NOW));
    }

    @Test public void carePlanFromTheBackend() throws Exception {
        JSONObject b = Fixtures.load("care_plan_response.json");
        assertTrue(BackendPlan.isBackendShape(b));
        assertFalse(BackendPlan.isBackendShape(Fixtures.load("care_plan.json")));
        CarePlan p = plan(b);
        assertEquals("Bahadur", p.patient.displayName());
        assertNull(p.patient.phone);
        // Enrolled 2026-11-02 at 09:05 in New York, for 30 days: 2026-11-02 to 2026-12-01.
        assertEquals(LocalDate.of(2026, 11, 2), p.monitoring.startDate);
        assertEquals(30, p.monitoring.lengthDays());
        assertEquals("parkinsons", p.conditions.get(0).packId);
        assertEquals(1, p.conditions.get(0).packVersion);
        assertFalse(p.careTeam.isSet());
        assertEquals(60, p.settings.syncIntervalMinutes);
        assertNull(p.settings.checkinTime);
        Medicine levodopa = p.prescription.medicines.get(0);
        assertEquals("9b1f6c2e-7a3d-4c8e-b5f4-2d6e8a0c1b3f", levodopa.medicineId);
        assertEquals(4, levodopa.timesPerDay);
        assertEquals(LocalTime.of(12, 0), levodopa.times.get(1));
        assertNull(levodopa.startDate);
        assertTrue(p.appointments.isEmpty());
    }

    /** Captured from the Backend's own code (branch dhruv @ 903c500) on 2026-10-25, after a nurse set a prescription. */
    @Test public void aCarePlanTheBackendSentParses() throws Exception {
        CarePlan p = plan(Fixtures.load("care_plan_response_live.json"));
        assertEquals("Test", p.patient.displayName());
        assertEquals(LocalDate.of(2026, 10, 25), p.monitoring.startDate);   // 05:13 UTC is 01:13 in New York
        assertEquals(30, p.monitoring.lengthDays());
        assertEquals("parkinsons", p.packs.get(0).id);
        assertEquals(5, p.packs.get(0).questions.size());
        assertEquals("743ffb83-974e-4ec9-bcd2-f73052275918", p.prescription.medicines.get(0).medicineId);
        assertEquals(4, p.prescription.medicines.get(0).times.size());
        assertFalse(p.careTeam.isSet());
    }

    /** Captured from the Backend's app-sync branch on 2026-10-25: care team, appointments, settings, prescriber. */
    @Test public void theBackendsCareTeamAppointmentsAndSettingsAreKept() throws Exception {
        CarePlan p = plan(Fixtures.load("care_plan_response_app_sync.json"));
        assertTrue(p.careTeam.isSet());
        assertEquals("Dr. Priya Raman", p.careTeam.doctor);
        assertEquals(1, p.appointments.size());
        assertEquals("video", p.appointments.get(0).type);
        assertEquals(Instant.parse("2026-11-20T15:30:00Z"), p.appointments.get(0).start);
        assertEquals("Dr. Priya Raman", p.prescription.prescribedBy);
        assertEquals(Instant.parse("2026-10-25T15:53:02Z"), p.prescription.updatedAt);   // the app keeps whole seconds
        assertNull(p.settings.checkinTime);   // the pack's time applies
        assertEquals(60, p.settings.syncIntervalMinutes);
        assertEquals("left", p.settings.watch.wrist);
        assertEquals(LocalTime.of(7, 0), p.settings.watch.from);
        assertEquals(LocalTime.of(22, 0), p.settings.watch.to);
    }

    @Test public void theBackendsCheckinTimeAndSyncIntervalAreUsed() throws Exception {
        JSONObject b = Fixtures.load("care_plan_response_app_sync.json");
        b.getJSONObject("settings").put("checkin_time", "19:30").put("sync_interval_minutes", 30).remove("watch");
        CarePlan p = plan(b);
        assertEquals(LocalTime.of(19, 30), p.settings.checkinTime);
        assertEquals(30, p.settings.syncIntervalMinutes);
        assertEquals(WatchConfig.DEFAULT_RATE_HZ, p.settings.watch.rateHz);
    }

    @Test public void theBackendsMetricNamesAreTheAppsAndModelOutputsAreLeftOut() throws Exception {
        CarePlan p = plan(Fixtures.load("care_plan_response.json"));
        assertEquals(Arrays.asList("steps", "sleep_session", "resting_heart_rate"), Arrays.asList(p.metrics().toArray()));
    }

    @Test public void versionsComeFromTheContent() throws Exception {
        JSONObject b = Fixtures.load("care_plan_response.json");
        CarePlan p = plan(b);
        assertTrue(p.version > 0);
        assertEquals(p.version, plan(new JSONObject(b.toString())).version);   // the same answer, the same version
        JSONObject changed = new JSONObject(b.toString());
        changed.getJSONArray("prescriptions").getJSONObject(0).put("id", "0c4e2a1b-0000-4000-8000-000000000001");
        CarePlan q = plan(changed);
        assertNotEquals(p.version, q.version);
        assertNotEquals(p.prescription.version, q.prescription.version);
    }

    @Test public void aCareTeamEntryIsUsedWhenTheBackendSendsOne() throws Exception {
        JSONObject b = Fixtures.load("care_plan_response.json");
        b.put("care_team", new JSONArray().put(new JSONObject().put("doctor", "Dr. Priya Raman")
                .put("hospital", "Charles River Medical Center").put("clinic_phone", "(617) 555-0142")));
        CarePlan p = plan(b);
        assertTrue(p.careTeam.isSet());
        assertEquals("6175550142", p.careTeam.dialNumber());
    }

    @Test public void canonicalJsonIgnoresKeyOrder() throws Exception {
        JSONObject a = new JSONObject("{\"x\": 1, \"y\": [true, null, {\"b\": 2, \"a\": \"t\"}]}");
        JSONObject b = new JSONObject("{\"y\": [true, null, {\"a\": \"t\", \"b\": 2}], \"x\": 1}");
        assertEquals(Js.canonical(a), Js.canonical(b));
        assertEquals("{\"x\":1,\"y\":[true,null,{\"a\":\"t\",\"b\":2}]}", Js.canonical(a));
    }

    @Test public void takenSkippedAndUndoneDosesAreSentMissedOnesStay() throws Exception {
        Dose d = new Dose(4, "med_a", LocalDate.of(2026, 11, 14), LocalTime.of(8, 0), Instant.parse("2026-11-14T13:00:00Z"));
        JSONObject taken = d.toJson(Dose.TAKEN, Instant.parse("2026-11-14T13:07:00Z"));
        JSONObject skipped = d.toJson(Dose.SKIPPED, Instant.parse("2026-11-14T13:07:00Z"));
        JSONObject missed = d.toJson(Dose.MISSED, Instant.parse("2026-11-14T16:00:00Z"));
        JSONObject undone = d.toJson(Dose.UNDONE, Instant.parse("2026-11-14T13:09:00Z"));
        assertEquals("2026-11-14T13:07:00Z", taken.getString("taken_at"));
        assertFalse(skipped.has("taken_at"));
        assertFalse(undone.has("taken_at"));
        JSONObject body = Uploads.body(Outbox.DOSE, new JSONArray().put(skipped).put(taken).put(missed).put(undone));
        JSONArray sent = body.getJSONArray("doses");
        assertEquals(3, sent.length());
        assertEquals("skipped", sent.getJSONObject(0).getString("status"));
        assertEquals("undone", sent.getJSONObject(2).getString("status"));
        assertNull(Uploads.body(Outbox.DOSE, new JSONArray().put(missed)));
    }

    @Test public void aDoseLoggedLateSendsWhenItWasTaken() throws Exception {
        Dose d = new Dose(4, "med_a", LocalDate.of(2026, 11, 14), LocalTime.of(8, 0), Instant.parse("2026-11-14T13:00:00Z"));
        JSONObject late = d.toJson(Dose.TAKEN, Instant.parse("2026-11-14T14:30:00Z"), Instant.parse("2026-11-14T13:00:00Z"));
        assertEquals("2026-11-14T13:00:00Z", late.getString("taken_at"));
        assertEquals("2026-11-14T14:30:00Z", late.getString("recorded_at"));
        assertEquals("2026-11-14T13:00:00Z", late.getString("scheduled_for"));
    }

    @Test public void aResponseGoesAloneAndReadingsInAList() throws Exception {
        JSONObject r = Fixtures.load("responses_request.json");
        Fixtures.assertSameJson(r, Uploads.body(Outbox.RESPONSE, new JSONArray().put(r)));
        JSONObject readings = Uploads.body(Outbox.READING, new JSONArray().put(new JSONObject().put("client_id", "x")));
        assertEquals(1, readings.getJSONArray("readings").length());
    }

    @Test(expected = IllegalArgumentException.class)
    public void twoResponsesInOneCallAreRefused() throws Exception {
        Uploads.body(Outbox.RESPONSE, new JSONArray().put(new JSONObject()).put(new JSONObject()));
    }

    @Test public void theBackendsSavedAnswersCountAsAccepted() {
        assertEquals(1, UploadResult.parse(Fixtures.load("doses_saved.json")).accepted);
        assertEquals(1, UploadResult.parse(Fixtures.load("response_saved.json")).accepted);
        assertTrue(UploadResult.parse(Fixtures.load("response_saved.json")).rejected.isEmpty());
    }

    @Test public void theBackendsMessagesBecomeCodes() throws Exception {
        assertEquals(ApiError.ENROLLMENT_ENDED, ApiError.parse(Fixtures.load("error_detail.json")).code);
        assertEquals(ApiError.VALIDATION_FAILED, ApiError.parse(Fixtures.load("error_validation.json")).code);
        assertEquals(ApiError.UNAUTHORIZED, detail("Missing or invalid sign-in."));
        assertEquals(ApiError.NOT_ENROLLED,
                detail("This account isn't linked to a patient yet. Enter the code from your discharge sheet."));
        assertEquals(ApiError.INVALID_CODE, detail("This code is invalid or has expired. Ask your care team for a new one."));
        assertEquals(ApiError.ALREADY_ENROLLED, detail("This account is already linked to a patient."));
        assertEquals(ApiError.NOT_FOUND, detail("Not Found"));
        assertNull(detail("Movement recordings are only for Parkinson's patients."));
    }

    private static String detail(String message) throws Exception {
        return ApiError.parse(new JSONObject().put("detail", message)).code;
    }

    @Test public void the403sMeanEndedOrEnrollAgain() {
        assertEquals(CallOutcome.ENDED, CallOutcome.of(403, ApiError.ENROLLMENT_ENDED));
        assertEquals(CallOutcome.ENROLL_AGAIN, CallOutcome.of(403, ApiError.NOT_ENROLLED));
        assertEquals(CallOutcome.DROP, CallOutcome.of(403, null));
        assertEquals(CallOutcome.ENROLL_AGAIN, CallOutcome.of(401, ApiError.UNAUTHORIZED));
        assertEquals(CallOutcome.DROP, CallOutcome.of(400, ApiError.INVALID_CODE));
    }

    @Test public void aMedicineWithANewIdButTheSameNameIsNotStoppedAndAdded() throws Exception {
        CarePlan before = plan(Fixtures.load("care_plan_response.json"));
        JSONObject b = Fixtures.load("care_plan_response.json");
        JSONObject levodopa = b.getJSONArray("prescriptions").getJSONObject(0);
        levodopa.put("id", "0c4e2a1b-0000-4000-8000-000000000001").put("times", new JSONArray().put("07:00").put("13:00"));
        b.getJSONArray("prescriptions").put(new JSONObject().put("id", "0c4e2a1b-0000-4000-8000-000000000002")
                .put("name", "Rasagiline").put("dose", "1 mg").put("times", new JSONArray().put("08:00")));
        PrescriptionChange c = PrescriptionChange.between(before.prescription, plan(b).prescription);
        assertTrue(c.removed.isEmpty());
        assertEquals("Rasagiline", c.added.get(0).name);
        assertEquals(1, c.changed.size());
        assertTrue(c.changed.get(0).timesChanged);
        assertFalse(c.changed.get(0).nameChanged);
    }
}
