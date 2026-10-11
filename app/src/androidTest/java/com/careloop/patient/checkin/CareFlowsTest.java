package com.careloop.patient.checkin;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.careloop.patient.Prefs;
import com.careloop.patient.core.api.Bodies;
import com.careloop.patient.core.dose.Dose;
import com.careloop.patient.core.json.Js;
import com.careloop.patient.core.pack.Answers;
import com.careloop.patient.core.pack.SafetyRule;
import com.careloop.patient.core.plan.CarePlan;
import com.careloop.patient.core.reading.ClientIds;
import com.careloop.patient.core.reading.Metric;
import com.careloop.patient.core.reading.Reading;
import com.careloop.patient.core.sync.Outbox;
import com.careloop.patient.crypto.TokenStore;
import com.careloop.patient.data.LocalStore;
import com.careloop.patient.meds.Medicines;
import com.careloop.patient.net.ApiProvider;
import com.careloop.patient.privacy.Cleanup;
import com.careloop.patient.safety.Safety;
import com.careloop.patient.sync.SyncEngine;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Check-in answers and missed doses on a device, with the demo patient's two packs. */
@RunWith(AndroidJUnit4.class)
public class CareFlowsTest {
    private Context app;
    private LocalStore store;

    @Before public void enroll() throws Exception {
        app = InstrumentationRegistry.getInstrumentation().getTargetContext().getApplicationContext();
        Cleanup.run(app, Prefs.FORGOT_CODE);
        Bodies.EnrollResult r = ApiProvider.get(app).enroll("DEMO-CARE");
        TokenStore.save(app, r.patientToken);
        store = LocalStore.get(app);
        store.saveCarePlan(r.carePlanJson, null);
        Prefs.get(app).setEnrolled(r.carePlan.monitoring.startDate, r.carePlan.monitoring.endDate);
        Prefs.get(app).setOnboardingDone(true);
    }

    @After public void tearDown() { Cleanup.run(app, Prefs.FORGOT_CODE); }

    @Test public void oneResponsePerPackWithOnlyItsQuestions() throws Exception {
        Answers a = new Answers();
        a.set("meal_size", "Large");
        a.set("symptoms", Collections.singletonList("None"));
        a.set("headache", 2.0);
        a.set("salt_meal", "No");
        List<SafetyRule> hits = CheckIns.submit(app, a);
        assertTrue(hits.isEmpty());
        List<LocalStore.Item> items = store.pending(Outbox.RESPONSE, 50);
        assertEquals(2, items.size());
        for (LocalStore.Item it : items) {
            JSONObject answers = Js.obj(it.body, "answers");
            String pack = Js.str(it.body, "pack_id");
            assertEquals("patient", Js.str(it.body, "trigger"));
            assertTrue(answers.has("symptoms"));   // asked by both packs, sent to both
            if ("diabetes_t2".equals(pack)) {
                assertTrue(answers.has("meal_size"));
                assertFalse(answers.has("headache"));
            } else {
                assertEquals("hypertension", pack);
                assertTrue(answers.has("headache"));
                assertFalse(answers.has("meal_size"));
            }
        }
        assertEquals(LocalDate.now(), Prefs.get(app).checkInDoneDate());
    }

    @Test public void safetyRulesUseAnswersAndRecentReadingsMostUrgentFirst() {
        Reading bp = Reading.bloodPressure(ClientIds.random(), Instant.now().minus(Duration.ofMinutes(10)), 186, 104, null,
                Reading.ENTRY_MANUAL);
        SyncEngine.queueReadings(store, Collections.singletonList(bp));
        Answers a = new Answers();
        a.set("meal_size", "Small");
        a.set("symptoms", Arrays.asList("Blurry vision"));
        a.set("headache", 8.0);
        a.set("salt_meal", "Yes");
        List<SafetyRule> hits = CheckIns.submit(app, a);
        assertEquals("BP_CRISIS_SYMPTOMS", hits.get(0).id);   // call 911 outranks call the care team
        assertEquals(SafetyRule.SHOW_CALL_911, hits.get(0).show);
        assertEquals("BP_CRISIS", hits.get(1).id);
    }

    @Test public void aDoseUnmarkedThreeHoursIsMissedOnceAndCanStillBeTaken() {
        // A dose row from 4 hours ago, as if the phone had known the schedule then.
        ZoneId zone = ZoneId.systemDefault();
        Instant at = Instant.now().minus(Duration.ofHours(4));
        LocalDate day = at.atZone(zone).toLocalDate();
        LocalTime time = at.atZone(zone).toLocalTime().withSecond(0).withNano(0);
        Dose d = new Dose(4, "med_a", day, time, day.atTime(time).atZone(zone).toInstant());
        com.careloop.patient.data.DoseRow row = new com.careloop.patient.data.DoseRow();
        row.clientId = d.clientId();
        row.prescriptionVersion = 4;
        row.medicineId = "med_a";
        row.date = day.toString();
        row.slot = Js.hhmm(time);
        row.scheduledForMs = d.scheduledFor.toEpochMilli();
        store.dao().putDoses(Collections.singletonList(row));
        store.setDoseStatus(d.clientId(), Dose.PENDING, null);

        assertEquals(1, Medicines.markMissed(app, store, Instant.now()));
        assertEquals(0, Medicines.markMissed(app, store, Instant.now()));   // only once
        List<LocalStore.Item> q = store.pending(Outbox.DOSE, 10);
        assertEquals(1, q.size());
        assertEquals("missed", Js.str(q.get(0).body, "status"));

        Medicines.mark(app, d.clientId(), Dose.TAKEN);   // late, but taken: same client_id, the API keeps the latest
        q = store.pending(Outbox.DOSE, 10);
        assertEquals(1, q.size());
        assertEquals("taken", Js.str(q.get(0).body, "status"));
        assertEquals(d.clientId(), q.get(0).clientId);
    }

    @Test public void aCatchUpBatchIsJudgedByItsNewestValue() {
        Instant now = Instant.now();
        Reading high = Reading.point(ClientIds.random(), Metric.BLOOD_GLUCOSE, now.minus(Duration.ofHours(3)), 320, null,
                null, Reading.ENTRY_DEVICE);
        Reading low = Reading.point(ClientIds.random(), Metric.BLOOD_GLUCOSE, now.minus(Duration.ofMinutes(10)), 48, null,
                null, Reading.ENTRY_DEVICE);
        List<Reading> batch = Arrays.asList(high, low);   // oldest first, as a catch-up read returns them
        SyncEngine.queueReadings(store, batch);
        CarePlan plan = store.carePlan();
        assertEquals("GLUCOSE_VERY_LOW", Safety.ruleForNewReadings(plan, Safety.recentFacts(store, now), batch, now).id);

        // A later blood pressure in range does not raise the blood sugar alert again.
        Reading bp = Reading.bloodPressure(ClientIds.random(), now, 122, 78, null, Reading.ENTRY_DEVICE);
        SyncEngine.queueReadings(store, Collections.singletonList(bp));
        assertNull(Safety.ruleForNewReadings(plan, Safety.recentFacts(store, now), Collections.singletonList(bp), now));
    }

    @Test public void aPendingDoseFollowsANewTimeZone() {
        java.util.TimeZone old = java.util.TimeZone.getDefault();
        ZoneId ny = ZoneId.of("America/New_York");
        ZoneId honolulu = ZoneId.of("Pacific/Honolulu");
        try {
            java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone(ny));
            Medicines.refresh(app, store.carePlan());
            LocalDate tomorrow = LocalDate.now(ny).plusDays(1);
            LocalStore.DoseEntry e = store.doses(tomorrow.atStartOfDay(ny).toInstant(),
                    tomorrow.plusDays(1).atStartOfDay(ny).toInstant()).get(0);
            assertEquals(e.dose.date.atTime(e.dose.time).atZone(ny).toInstant(), e.dose.scheduledFor);

            java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone(honolulu));   // the patient flies west
            Medicines.refresh(app, store.carePlan());
            LocalStore.DoseEntry after = store.dose(e.dose.clientId());
            assertEquals(e.dose.date.atTime(e.dose.time).atZone(honolulu).toInstant(), after.dose.scheduledFor);
            assertTrue(after.isPending());
        } finally {
            java.util.TimeZone.setDefault(old);
        }
    }

    /** The headache comes first, the blood pressure second: the reading is checked with the answers, so 911 wins. */
    @Test public void aReadingAfterACheckInIsCheckedWithItsAnswers() {
        Answers a = new Answers();
        a.set("meal_size", "Small");
        a.set("symptoms", Collections.singletonList("None"));
        a.set("headache", 8.0);
        a.set("salt_meal", "No");
        assertTrue(CheckIns.submit(app, a).isEmpty());   // no blood pressure yet
        List<SafetyRule> hits = com.careloop.patient.readings.ManualReadings.save(app,
                com.careloop.patient.readings.ManualReadings.bloodPressure(Instant.now(), 190, 100));
        assertEquals("BP_CRISIS_SYMPTOMS", hits.get(0).id);
    }

    /** "Confused" in the last check-in matched at the time; a normal blood sugar later does not raise it again. */
    @Test public void anOldAnswerAloneDoesNotAlertAgain() {
        Answers a = new Answers();
        a.set("meal_size", "Small");
        a.set("symptoms", Collections.singletonList("Confused"));
        a.set("headache", 1.0);
        a.set("salt_meal", "No");
        assertEquals("GLUCOSE_VERY_LOW", CheckIns.submit(app, a).get(0).id);
        Instant now = Instant.now();
        Reading normal = Reading.point(ClientIds.random(), Metric.BLOOD_GLUCOSE, now, 110, null, null, Reading.ENTRY_DEVICE);
        SyncEngine.queueReadings(store, Collections.singletonList(normal));
        assertNull(Safety.ruleForNewReadings(store.carePlan(), Safety.recentFacts(store, now),
                Collections.singletonList(normal), now));
    }
}
