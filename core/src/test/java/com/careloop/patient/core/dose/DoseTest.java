package com.careloop.patient.core.dose;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.careloop.patient.core.contract.Fixtures;
import com.careloop.patient.core.plan.CarePlan;
import com.careloop.patient.core.plan.Medicine;
import com.careloop.patient.core.plan.Prescription;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class DoseTest {
    static final ZoneId NY = ZoneId.of("America/New_York");

    static Prescription contractPrescription() throws Exception {
        return CarePlan.parse(Fixtures.load("care_plan.json")).prescription;
    }

    @Test public void doseBodyMatchesContract() throws Exception {
        List<Dose> day = DoseSchedule.build(contractPrescription(), LocalDate.of(2026, 11, 14), LocalDate.of(2026, 11, 14), NY);
        Dose metforminMorning = day.get(0);
        assertEquals("dose:4:med_a:2026-11-14:08:00", metforminMorning.clientId());
        assertEquals(Instant.parse("2026-11-14T13:00:00Z"), metforminMorning.scheduledFor);   // 08:00 in New York
        JSONObject body = new JSONObject().put("doses", new JSONArray()
                .put(metforminMorning.toJson(Dose.TAKEN, Instant.parse("2026-11-14T13:07:00Z"))));
        Fixtures.assertSameJson(Fixtures.load("doses_request.json"), body);
    }

    @Test public void scheduleFollowsTimesAndDates() throws Exception {
        Prescription p = contractPrescription();
        // Metformin x2 and Example C x3 from 2026-11-14; Example C ends 2026-12-14.
        assertEquals(5, DoseSchedule.build(p, LocalDate.of(2026, 11, 14), LocalDate.of(2026, 11, 14), NY).size());
        assertEquals(0, DoseSchedule.build(p, LocalDate.of(2026, 11, 13), LocalDate.of(2026, 11, 13), NY).size());
        assertEquals(5, DoseSchedule.build(p, LocalDate.of(2026, 12, 14), LocalDate.of(2026, 12, 14), NY).size());
        assertEquals(2, DoseSchedule.build(p, LocalDate.of(2026, 12, 15), LocalDate.of(2026, 12, 15), NY).size());
        assertEquals(35, DoseSchedule.build(p, LocalDate.of(2026, 11, 14), LocalDate.of(2026, 11, 20), NY).size());
        List<Dose> day = DoseSchedule.build(p, LocalDate.of(2026, 11, 14), LocalDate.of(2026, 11, 14), NY);
        List<String> ids = new ArrayList<>();
        for (Dose d : day) ids.add(d.clientId());
        assertEquals(Arrays.asList("dose:4:med_a:2026-11-14:08:00", "dose:4:med_c:2026-11-14:08:00",
                "dose:4:med_c:2026-11-14:14:00", "dose:4:med_a:2026-11-14:20:00", "dose:4:med_c:2026-11-14:20:00"), ids);
    }

    @Test public void missedThreeHoursAfterItsTime() throws Exception {
        Dose d = DoseSchedule.build(contractPrescription(), LocalDate.of(2026, 11, 14), LocalDate.of(2026, 11, 14), NY).get(0);
        assertFalse(d.isMissedAt(Instant.parse("2026-11-14T15:59:59Z")));
        assertTrue(d.isMissedAt(Instant.parse("2026-11-14T16:00:00Z")));
    }

    @Test(expected = IllegalArgumentException.class)
    public void pendingIsNeverSent() throws Exception {
        DoseSchedule.build(contractPrescription(), LocalDate.of(2026, 11, 14), LocalDate.of(2026, 11, 14), NY).get(0)
                .toJson(Dose.PENDING, Instant.now());
    }

    @Test public void daylightSavingKeepsLocalTime() throws Exception {
        // 2026-11-01 is the US fall-back day: 08:00 New York is 13:00 UTC after it, 12:00 UTC before it.
        Prescription p = new Prescription(1, null, null, Collections.singletonList(new Medicine("m", "A", "1 mg", 1,
                Collections.singletonList(LocalTime.of(8, 0)), LocalDate.of(2026, 10, 31), null, null)));
        List<Dose> d = DoseSchedule.build(p, LocalDate.of(2026, 10, 31), LocalDate.of(2026, 11, 1), NY);
        assertEquals(Instant.parse("2026-10-31T12:00:00Z"), d.get(0).scheduledFor);
        assertEquals(Instant.parse("2026-11-01T13:00:00Z"), d.get(1).scheduledFor);
    }

    @Test public void prescriptionChange() throws Exception {
        Prescription before = contractPrescription();
        Medicine a = before.medicine("med_a");
        Medicine aNew = new Medicine("med_a", a.name, "1000 mg", 2, a.times, a.startDate, a.endDate, a.instructions);
        Medicine b = new Medicine("med_b", "Lisinopril", "10 mg", 1, Collections.singletonList(LocalTime.of(8, 0)),
                LocalDate.of(2026, 11, 20), null, null);
        Prescription after = new Prescription(5, Instant.parse("2026-11-20T10:00:00Z"), "Dr. Priya Raman",
                Arrays.asList(aNew, b));
        PrescriptionChange c = PrescriptionChange.between(before, after);
        assertEquals(4, c.fromVersion);
        assertEquals(5, c.toVersion);
        assertEquals("med_b", c.added.get(0).medicineId);
        assertEquals("med_c", c.removed.get(0).medicineId);
        assertEquals(1, c.changed.size());
        assertTrue(c.changed.get(0).doseChanged);
        assertFalse(c.changed.get(0).timesChanged);
        assertTrue(PrescriptionChange.between(before, before).isEmpty());
    }

    @Test public void aNewStartDateOrNameIsAChange() throws Exception {
        Prescription before = contractPrescription();
        Medicine a = before.medicine("med_a");
        Medicine later = new Medicine("med_a", a.name, a.dose, a.timesPerDay, a.times, LocalDate.of(2026, 12, 1),
                a.endDate, a.instructions);
        Medicine renamed = new Medicine("med_a", "Metformin XR", a.dose, a.timesPerDay, a.times, a.startDate,
                a.endDate, a.instructions);
        List<Medicine> others = new java.util.ArrayList<>(before.medicines);
        others.remove(a);
        List<Medicine> withLater = new java.util.ArrayList<>(others);
        withLater.add(later);
        List<Medicine> withRenamed = new java.util.ArrayList<>(others);
        withRenamed.add(renamed);
        PrescriptionChange c = PrescriptionChange.between(before, new Prescription(5, null, null, withLater));
        assertEquals(1, c.changed.size());
        assertTrue(c.changed.get(0).startDateChanged);
        c = PrescriptionChange.between(before, new Prescription(5, null, null, withRenamed));
        assertTrue(c.changed.get(0).nameChanged);
    }

    @Test public void aReminderMovedLaterDelaysMissed() {
        LocalDate day = LocalDate.of(2026, 11, 14);
        Dose d = new Dose(4, "med_a", day, LocalTime.of(8, 0), day.atTime(8, 0).atZone(NY).toInstant());
        Instant reminder = d.reminderAt(LocalTime.of(11, 30), NY);
        assertEquals(day.atTime(11, 30).atZone(NY).toInstant(), reminder);
        Instant elevenAm = day.atTime(11, 0).atZone(NY).toInstant();
        assertTrue(d.isMissedAt(elevenAm));                    // by the slot alone
        assertFalse(d.isMissedAt(elevenAm, reminder));         // not before the moved reminder has rung
        assertTrue(d.isMissedAt(day.atTime(14, 30).atZone(NY).toInstant(), reminder));
        // A reminder moved earlier does not make the dose missed earlier.
        assertFalse(d.isMissedAt(day.atTime(10, 0).atZone(NY).toInstant(), d.reminderAt(LocalTime.of(6, 0), NY)));
    }

    @Test public void aReminderMovedPastMidnightRingsThatNight() {
        LocalDate day = LocalDate.of(2026, 11, 14);
        Dose late = new Dose(4, "med_c", day, LocalTime.of(22, 0), day.atTime(22, 0).atZone(NY).toInstant());
        assertEquals(day.plusDays(1).atTime(0, 15).atZone(NY).toInstant(), late.reminderAt(LocalTime.of(0, 15), NY));
        Dose early = new Dose(4, "med_a", day, LocalTime.of(0, 30), day.atTime(0, 30).atZone(NY).toInstant());
        assertEquals(day.minusDays(1).atTime(23, 45).atZone(NY).toInstant(), early.reminderAt(LocalTime.of(23, 45), NY));
    }
}
