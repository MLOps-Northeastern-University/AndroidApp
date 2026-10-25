package com.careloop.patient.core.contract;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.careloop.patient.core.api.Bodies;
import com.careloop.patient.core.pack.Pack;
import com.careloop.patient.core.pack.Question;
import com.careloop.patient.core.plan.Appointment;
import com.careloop.patient.core.plan.CarePlan;
import com.careloop.patient.core.plan.Medicine;
import com.careloop.patient.core.plan.Monitoring;

import org.junit.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Arrays;

/**
 * Endpoint 1 as the Backend has it, and the care plan as the app keeps it (the contract's shape). The Backend's
 * care plan and its conversion are in BackendContractTest.
 */
public class CarePlanContractTest {

    @Test public void enrollRequestMatchesBackend() throws Exception {
        Fixtures.assertSameJson(Fixtures.load("enroll_request.json"), Bodies.enroll("  k7qm-3xpa "));
    }

    @Test public void enrollResponseNamesThePatient() throws Exception {
        Bodies.EnrollResult r = Bodies.EnrollResult.parse(Fixtures.load("enroll_response.json"));
        assertEquals("Bahadur Washington", r.patientName);
        assertEquals(Arrays.asList("parkinsons"), r.conditions);
        assertEquals(30, r.monitoringDays);
    }

    @Test public void carePlanFields() throws Exception {
        CarePlan p = CarePlan.parse(Fixtures.load("care_plan.json"));
        assertEquals(7, p.version);
        assertEquals("Ayush", p.patient.displayName());
        assertEquals("(617) 555-0101", p.patient.phone);
        assertNull(p.patient.email);
        assertEquals(LocalDate.of(2026, 11, 2), p.monitoring.startDate);
        assertEquals(LocalDate.of(2026, 12, 31), p.monitoring.endDate);
        assertEquals(60, p.monitoring.lengthDays());
        assertEquals(13, p.monitoring.dayNumber(LocalDate.of(2026, 11, 14)));
        assertEquals(Monitoring.STATE_ACTIVE, p.monitoring.state(LocalDate.of(2026, 12, 31)));
        assertEquals(Monitoring.STATE_ENDED, p.monitoring.state(LocalDate.of(2027, 1, 1)));
        assertEquals("Dr. Priya Raman", p.careTeam.doctor);
        assertEquals("6175550142", p.careTeam.dialNumber());
        assertEquals("diabetes_t2", p.conditions.get(0).packId);
        assertEquals(LocalTime.of(20, 0), p.settings.checkinTime);
        assertEquals(60, p.settings.syncIntervalMinutes);
    }

    @Test public void prescriptionFields() throws Exception {
        CarePlan p = CarePlan.parse(Fixtures.load("care_plan.json"));
        assertEquals(4, p.prescription.version);
        assertEquals(Instant.parse("2026-11-14T15:20:00Z"), p.prescription.updatedAt);
        Medicine a = p.prescription.medicine("med_a");
        assertEquals("Metformin", a.name);
        assertEquals(Arrays.asList(LocalTime.of(8, 0), LocalTime.of(20, 0)), a.times);
        assertNull(a.endDate);
        assertEquals("with food", a.instructions);
        Medicine c = p.prescription.medicine("med_c");
        assertEquals(3, c.timesPerDay);
        assertEquals(LocalDate.of(2026, 12, 14), c.endDate);
        assertNull(c.instructions);
        assertTrue(c.activeOn(LocalDate.of(2026, 12, 14)));
        assertFalse(c.activeOn(LocalDate.of(2026, 12, 15)));
        assertFalse(c.activeOn(LocalDate.of(2026, 11, 13)));
    }

    @Test public void appointmentFields() throws Exception {
        Appointment a = CarePlan.parse(Fixtures.load("care_plan.json")).appointments.get(0);
        assertEquals("apt_31", a.id);
        assertEquals(Instant.parse("2026-11-20T15:30:00Z"), a.start);
        assertTrue(a.isVideo());
        assertNull(a.location);
        assertEquals("confirmed", a.status);
    }

    @Test public void packFields() throws Exception {
        CarePlan p = CarePlan.parse(Fixtures.load("care_plan.json"));
        Pack pack = p.pack("diabetes_t2");
        assertEquals(1, pack.version);
        assertEquals(LocalTime.of(20, 0), pack.askTime);
        assertEquals("diabetes-spike", pack.modelFamily);
        assertEquals("GLUCOSE_VERY_HIGH", pack.safetyRules.get(0).id);
        assertEquals("glucose_mg_dl > 300", pack.safetyRules.get(0).when);
        assertEquals(Arrays.asList("blood_glucose", "steps", "sleep_session", "heart_rate"),
                Arrays.asList(p.metrics().toArray()));
        assertEquals(2, p.questions().size());
        assertEquals(Question.CHOICE, p.questions().get(0).type);
        assertEquals(Question.MULTI, p.questions().get(1).type);
        assertEquals(4, p.questions().get(1).options.size());
    }

    @Test public void upcomingAppointmentsLeaveOutEndedOnes() throws Exception {
        CarePlan p = CarePlan.parse(Fixtures.load("care_plan.json"));
        assertEquals(1, p.upcoming(Instant.parse("2026-11-20T15:45:00Z")).size());   // still going on
        assertEquals(0, p.upcoming(Instant.parse("2026-11-20T16:00:01Z")).size());
    }
}
