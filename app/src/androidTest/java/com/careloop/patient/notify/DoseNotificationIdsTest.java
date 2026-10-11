package com.careloop.patient.notify;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import android.content.Context;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.HashSet;
import java.util.Set;

/** Pending doses never share a notification id, so one reminder cannot replace or mark another. */
@RunWith(AndroidJUnit4.class)
public class DoseNotificationIdsTest {
    private Context app;

    @Before public void clear() {
        app = InstrumentationRegistry.getInstrumentation().getTargetContext().getApplicationContext();
        Notifications.cancelAll(app);
    }

    @After public void tearDown() { Notifications.cancelAll(app); }

    @Test public void aDayOfDosesGetsDifferentIds() {
        Set<Integer> ids = new HashSet<>();
        for (int d = 0; d < 7; d++) {
            for (String slot : new String[] {"08:00", "13:00", "20:00", "22:00"}) {
                for (String med : new String[] {"med_a", "med_b", "med_c"}) {
                    ids.add(Notifications.doseId(app, "dose:4:" + med + ":2026-11-1" + d + ":" + slot));
                }
            }
        }
        assertEquals(7 * 4 * 3, ids.size());
    }

    @Test public void aDoseKeepsItsIdUntilItIsMarked() {
        String a = "dose:4:med_a:2026-11-14:08:00";
        int first = Notifications.doseId(app, a);
        assertEquals(first, Notifications.doseId(app, a));   // the snooze shows it again under the same id
        Notifications.cancelDose(app, a);
        assertNotEquals(first, Notifications.doseId(app, a));   // freed: the next one is handed out
    }
}
