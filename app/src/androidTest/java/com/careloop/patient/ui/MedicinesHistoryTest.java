package com.careloop.patient.ui;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.action.ViewActions.scrollTo;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.withEffectiveVisibility;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static androidx.test.espresso.matcher.ViewMatchers.withSubstring;
import static androidx.test.espresso.matcher.ViewMatchers.withContentDescription;
import static androidx.test.espresso.matcher.ViewMatchers.withText;

import android.content.Context;
import android.os.SystemClock;
import android.view.View;

import androidx.test.core.app.ActivityScenario;
import androidx.test.espresso.NoMatchingViewException;
import androidx.test.espresso.matcher.ViewMatchers;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.careloop.patient.MainActivity;
import com.careloop.patient.Prefs;
import com.careloop.patient.R;
import com.careloop.patient.core.plan.CarePlan;
import com.careloop.patient.core.dose.Dose;
import com.careloop.patient.core.json.Js;
import com.careloop.patient.core.plan.Medicine;
import com.careloop.patient.data.DoseRow;
import com.careloop.patient.data.LocalStore;
import com.careloop.patient.privacy.Cleanup;
import com.careloop.patient.sync.Enrollment;

import org.hamcrest.Matcher;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Arrays;

/**
 * The last 7 days in Medicines: yesterday's row counts its doses, and tapping it lists each dose with what
 * happened to it. Yesterday's rows are written straight into the store, since a new enrollment has none.
 */
@RunWith(AndroidJUnit4.class)
public class MedicinesHistoryTest {
    private Context app;
    private Medicine med;

    @Before public void enroll() throws Exception {
        app = InstrumentationRegistry.getInstrumentation().getTargetContext().getApplicationContext();
        Cleanup.run(app, Prefs.FORGOT_CODE);
        CarePlan plan = Enrollment.run(app, "DEMO-CARE");   // signs in, enrolls, saves the plan
        LocalStore store = LocalStore.get(app);
        store.markPrescriptionSeen();
        Prefs.get(app).setOnboardingDone(true);

        med = plan.prescription.medicines.get(0);
        int version = plan.prescription.version;
        LocalDate yesterday = LocalDate.now().minusDays(1);
        DoseRow morning = row(version, med.medicineId, yesterday, LocalTime.of(8, 0));
        DoseRow evening = row(version, med.medicineId, yesterday, LocalTime.of(20, 0));
        store.dao().putDoses(Arrays.asList(morning, evening));
        store.setDoseStatus(morning.clientId, Dose.TAKEN, yesterday.atTime(8, 12).atZone(ZoneId.systemDefault()).toInstant());
        store.setDoseStatus(evening.clientId, Dose.MISSED, null);
    }

    @After public void tearDown() { Cleanup.run(app, Prefs.FORGOT_CODE); }

    private static DoseRow row(int version, String medicineId, LocalDate day, LocalTime time) {
        Instant at = day.atTime(time).atZone(ZoneId.systemDefault()).toInstant();
        Dose d = new Dose(version, medicineId, day, time, at);
        DoseRow row = new DoseRow();
        row.clientId = d.clientId();
        row.prescriptionVersion = version;
        row.medicineId = medicineId;
        row.date = day.toString();
        row.slot = Js.hhmm(time);
        row.scheduledForMs = at.toEpochMilli();
        return row;
    }

    /** The screens load on the app's own thread, which Espresso does not wait for. */
    private static void waitFor(Matcher<View> view) {
        long until = SystemClock.uptimeMillis() + 8000;
        while (true) {
            try {
                onView(view).check(matches(withEffectiveVisibility(ViewMatchers.Visibility.VISIBLE)));
                return;
            } catch (NoMatchingViewException | AssertionError e) {
                if (SystemClock.uptimeMillis() > until) throw e;
                SystemClock.sleep(200);
            }
        }
    }

    @Test public void tappingYesterdayListsEachDose() {
        try (ActivityScenario<MainActivity> ignored = ActivityScenario.launch(MainActivity.class)) {
            waitFor(withId(R.id.medicinesFragment));
            onView(withId(R.id.medicinesFragment)).perform(click());
            // Yesterday in the week strip: 2 doses due, the 8:00 taken at 8:12 (on time), the 20:00 missed.
            String day = Format.dayDate(LocalDate.now().minusDays(1));
            Matcher<View> yesterday = withContentDescription(app.getString(R.string.meds_week_day, day, 1, 2));
            waitFor(yesterday);
            onView(yesterday).perform(scrollTo(), click());

            String taken = app.getString(R.string.dose_status_taken, Format.time(LocalTime.of(8, 12)));
            onView(withSubstring(app.getString(R.string.meds_day_line, Format.time(LocalTime.of(8, 0)), med.name, taken)))
                    .check(matches(isDisplayed()));
            onView(withSubstring(app.getString(R.string.meds_day_line, Format.time(LocalTime.of(20, 0)), med.name,
                    app.getString(R.string.meds_day_missed)))).check(matches(isDisplayed()));
        }
    }
}
