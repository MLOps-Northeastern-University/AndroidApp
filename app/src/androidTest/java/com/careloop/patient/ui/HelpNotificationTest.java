package com.careloop.patient.ui;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.Manifest;
import android.app.Activity;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.os.SystemClock;
import android.service.notification.StatusBarNotification;
import android.view.View;

import androidx.test.espresso.NoMatchingViewException;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry;
import androidx.test.runner.lifecycle.Stage;

import com.careloop.patient.Config;
import com.careloop.patient.Prefs;
import com.careloop.patient.R;
import com.careloop.patient.core.api.Bodies;
import com.careloop.patient.core.pack.SafetyRule;
import com.careloop.patient.crypto.TokenStore;
import com.careloop.patient.data.LocalStore;
import com.careloop.patient.net.ApiProvider;
import com.careloop.patient.notify.Notifications;
import com.careloop.patient.privacy.Cleanup;

import org.hamcrest.Matcher;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

/** Tapping the safety notification opens Help for the rule that matched, not Today. */
@RunWith(AndroidJUnit4.class)
public class HelpNotificationTest {
    private Context app;
    private SafetyRule rule;

    @Before public void enroll() throws Exception {
        app = InstrumentationRegistry.getInstrumentation().getTargetContext().getApplicationContext();
        InstrumentationRegistry.getInstrumentation().getUiAutomation()
                .grantRuntimePermission(app.getPackageName(), Manifest.permission.POST_NOTIFICATIONS);
        Cleanup.run(app, Prefs.FORGOT_CODE);
        Bodies.EnrollResult r = ApiProvider.get(app).enroll("DEMO-CARE");
        TokenStore.save(app, r.patientToken);
        LocalStore store = LocalStore.get(app);
        store.saveCarePlan(r.carePlanJson, null);
        store.markPrescriptionSeen();
        Prefs.get(app).setEnrolled(r.carePlan.monitoring.startDate, r.carePlan.monitoring.endDate);
        Prefs.get(app).setOnboardingDone(true);
        for (SafetyRule s : r.carePlan.safetyRules()) if ("GLUCOSE_VERY_LOW".equals(s.id)) rule = s;
        assertNotNull(rule);
    }

    @After public void tearDown() {
        // The tap started MainActivity outside ActivityScenario: close it, so the next test starts clean.
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            for (Stage stage : Stage.values()) {
                for (Activity a : ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(stage)) a.finish();
            }
        });
        Cleanup.run(app, Prefs.FORGOT_CODE);
    }

    private static void waitFor(Matcher<View> view) {
        long until = SystemClock.uptimeMillis() + 8000;
        while (true) {
            try {
                onView(view).check(matches(isDisplayed()));
                return;
            } catch (NoMatchingViewException | AssertionError e) {
                if (SystemClock.uptimeMillis() > until) throw e;
                SystemClock.sleep(200);
            }
        }
    }

    @Test public void theNotificationOpensHelpForItsRule() throws Exception {
        Notifications.showHelp(app, rule);
        PendingIntent tap = null;
        long until = SystemClock.uptimeMillis() + 5000;   // posting goes through the system, so it is not instant
        while (tap == null && SystemClock.uptimeMillis() < until) {
            for (StatusBarNotification n : app.getSystemService(NotificationManager.class).getActiveNotifications()) {
                if (n.getId() == Config.NOTIF_SAFETY) tap = n.getNotification().contentIntent;
            }
            if (tap == null) SystemClock.sleep(100);
        }
        assertNotNull("the help notification was not posted", tap);
        tap.send();
        waitFor(withId(R.id.help_title));
        onView(withId(R.id.help_title)).check(matches(withText(rule.title)));
    }

    /** A check-in result for a screen the patient already left comes as the help notification, not nothing. */
    @Test public void aResultForAScreenThatIsGoneComesAsTheNotification() {
        app.getSystemService(NotificationManager.class).cancelAll();
        com.careloop.patient.ui.checkin.CheckInFragment gone = new com.careloop.patient.ui.checkin.CheckInFragment();
        assertTrue(com.careloop.patient.ui.help.HelpFragment.open(gone, app, java.util.Collections.singletonList(rule),
                R.id.action_check_in_to_help));
        boolean posted = false;
        long until = SystemClock.uptimeMillis() + 5000;
        while (!posted && SystemClock.uptimeMillis() < until) {
            for (StatusBarNotification n : app.getSystemService(NotificationManager.class).getActiveNotifications()) {
                if (n.getId() == Config.NOTIF_SAFETY) posted = true;
            }
            if (!posted) SystemClock.sleep(100);
        }
        assertTrue("no help notification", posted);
        assertFalse(com.careloop.patient.ui.help.HelpFragment.open(gone, app, java.util.Collections.emptyList(),
                R.id.action_check_in_to_help));
    }
}
