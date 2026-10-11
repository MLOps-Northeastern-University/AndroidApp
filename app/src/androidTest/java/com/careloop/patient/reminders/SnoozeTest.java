package com.careloop.patient.reminders;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.careloop.patient.Prefs;
import com.careloop.patient.core.api.Bodies;
import com.careloop.patient.crypto.TokenStore;
import com.careloop.patient.data.LocalStore;
import com.careloop.patient.meds.Medicines;
import com.careloop.patient.net.ApiProvider;
import com.careloop.patient.privacy.Cleanup;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

/** Snooze on a dose reminder sets its own alarm 10 minutes out, and setting the dose alarms again keeps it. */
@RunWith(AndroidJUnit4.class)
public class SnoozeTest {
    private Context app;

    @Before public void enroll() throws Exception {
        app = InstrumentationRegistry.getInstrumentation().getTargetContext().getApplicationContext();
        Cleanup.run(app, Prefs.FORGOT_CODE);
        Bodies.EnrollResult r = ApiProvider.get(app).enroll("DEMO-CARE");
        TokenStore.save(app, r.patientToken);
        LocalStore.get(app).saveCarePlan(r.carePlanJson, null);
        Prefs.get(app).setEnrolled(r.carePlan.monitoring.startDate, r.carePlan.monitoring.endDate);
        Prefs.get(app).setOnboardingDone(true);
        Medicines.refresh(app, r.carePlan);
    }

    @After public void tearDown() { Cleanup.run(app, Prefs.FORGOT_CODE); }

    private PendingIntent alarm(String kind, String key) {
        Intent i = new Intent(app, ReminderReceiver.class).setData(Alarms.uri(kind, key));
        return PendingIntent.getBroadcast(app, 0, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_NO_CREATE);
    }

    @Test public void snoozeSetsItsOwnAlarmThatSurvivesARefresh() {
        Instant now = Instant.now();
        List<LocalStore.DoseEntry> doses = LocalStore.get(app).doses(now, now.plus(Duration.ofDays(2)));
        assertFalse("the demo prescription has doses ahead", doses.isEmpty());
        String id = doses.get(0).dose.clientId();
        assertNull(alarm(Alarms.KIND_SNOOZE, id));
        new DoseActionReceiver().onReceive(app, new Intent(DoseActionReceiver.ACTION_SNOOZE)
                .putExtra(DoseActionReceiver.EXTRA_CLIENT_ID, id));
        assertNotNull(alarm(Alarms.KIND_SNOOZE, id));
        Alarms.rescheduleDoses(app);   // the 15-minute refresh
        assertNotNull("snooze kept", alarm(Alarms.KIND_SNOOZE, id));
        assertNotNull("the dose's own alarm is set too", alarm(Alarms.KIND_DOSE, id));
        Alarms.cancelAll(app);
        assertTrue(alarm(Alarms.KIND_SNOOZE, id) == null);
    }

    /** A refresh must not cancel an alarm whose time just passed: it may still be waiting in its window. */
    @Test public void aRefreshKeepsAnAlarmWaitingInItsWindow() {
        java.time.ZoneId zone = java.time.ZoneId.systemDefault();
        Instant at = Instant.now().minus(Duration.ofMinutes(2));
        java.time.LocalDate day = at.atZone(zone).toLocalDate();
        java.time.LocalTime time = at.atZone(zone).toLocalTime().withSecond(0).withNano(0);
        com.careloop.patient.core.dose.Dose d = new com.careloop.patient.core.dose.Dose(4, "med_a", day, time,
                day.atTime(time).atZone(zone).toInstant());
        com.careloop.patient.data.DoseRow row = new com.careloop.patient.data.DoseRow();
        row.clientId = d.clientId();
        row.prescriptionVersion = 4;
        row.medicineId = "med_a";
        row.date = day.toString();
        row.slot = com.careloop.patient.core.json.Js.hhmm(time);
        row.scheduledForMs = d.scheduledFor.toEpochMilli();
        LocalStore store = LocalStore.get(app);
        store.dao().putDoses(java.util.Collections.singletonList(row));
        store.setDoseStatus(d.clientId(), com.careloop.patient.core.dose.Dose.PENDING, null);
        Alarms.set(app, Alarms.KIND_DOSE, d.clientId(), Instant.now().plusSeconds(30));   // set earlier, not fired yet
        Alarms.rescheduleDoses(app);
        assertNotNull("still waiting", alarm(Alarms.KIND_DOSE, d.clientId()));
        Medicines.mark(app, d.clientId(), com.careloop.patient.core.dose.Dose.TAKEN);
        assertNull("marked: cancelled", alarm(Alarms.KIND_DOSE, d.clientId()));
    }
}
