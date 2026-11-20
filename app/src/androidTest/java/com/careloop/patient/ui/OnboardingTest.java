package com.careloop.patient.ui;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.clearText;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.action.ViewActions.closeSoftKeyboard;
import static androidx.test.espresso.action.ViewActions.scrollTo;
import static androidx.test.espresso.action.ViewActions.typeText;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static androidx.test.espresso.matcher.ViewMatchers.withText;

import android.content.Context;
import android.os.SystemClock;
import android.view.View;

import androidx.test.core.app.ActivityScenario;
import androidx.test.espresso.NoMatchingViewException;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.careloop.patient.MainActivity;
import com.careloop.patient.Prefs;
import com.careloop.patient.R;
import com.careloop.patient.privacy.Cleanup;

import org.hamcrest.Matcher;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * The start of onboarding through the real screens: welcome, consent, a wrong code (the contract's one
 * message), then the demo code, ending on "Is this your care team?" with the care team's names. Health
 * Connect's own permission screen is a system screen and is left out.
 */
@RunWith(AndroidJUnit4.class)
public class OnboardingTest {
    private Context app;

    @Before public void freshStart() {
        app = InstrumentationRegistry.getInstrumentation().getTargetContext().getApplicationContext();
        Cleanup.run(app, Prefs.FORGOT_CODE);
    }

    @After public void tearDown() { Cleanup.run(app, Prefs.FORGOT_CODE); }

    /** Enroll runs on the app's own thread, which Espresso does not wait for. */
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

    @Test public void welcomeToConfirmTheCareTeam() {
        try (ActivityScenario<MainActivity> ignored = ActivityScenario.launch(MainActivity.class)) {
            waitFor(withId(R.id.welcome_start));
            onView(withId(R.id.welcome_start)).perform(scrollTo(), click());
            waitFor(withId(R.id.consent_agree));
            onView(withId(R.id.consent_agree)).perform(scrollTo(), click());

            waitFor(withId(R.id.enroll_code));
            onView(withId(R.id.code_boxes_input)).perform(typeText("wrong-code"), closeSoftKeyboard());   // 8 letters send it
            onView(withId(R.id.enroll_submit)).perform(click());
            waitFor(withText(R.string.enroll_error_code));

            onView(withId(R.id.code_boxes_input)).perform(clearText(), typeText("demo-care"), closeSoftKeyboard());
            onView(withId(R.id.enroll_submit)).perform(click());
            waitFor(withText("Dr. Priya Raman"));
            onView(withId(R.id.confirm_hospital)).check(matches(withText("Charles River Medical Center")));
            onView(withId(R.id.confirm_yes)).check(matches(isDisplayed()));
        }
    }

    /** Two taps that both run before the screen changes: the second is ignored instead of crashing the app. */
    @Test public void aDoubleTapDoesNotCrash() {
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            waitFor(withId(R.id.welcome_start));
            scenario.onActivity(a -> {
                androidx.navigation.fragment.NavHostFragment host = (androidx.navigation.fragment.NavHostFragment)
                        a.getSupportFragmentManager().findFragmentById(R.id.nav_host);
                androidx.fragment.app.Fragment welcome = host.getChildFragmentManager().getPrimaryNavigationFragment();
                Nav.go(welcome, R.id.action_welcome_to_consent);
                Nav.go(welcome, R.id.action_welcome_to_consent);   // the second tap, from the consent screen
            });
            waitFor(withId(R.id.consent_agree));
        }
    }
}
