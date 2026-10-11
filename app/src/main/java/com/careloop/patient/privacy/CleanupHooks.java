package com.careloop.patient.privacy;

import android.content.Context;

import com.careloop.patient.model.ModelRuntime;
import com.careloop.patient.push.PushSetup;
import com.careloop.patient.reminders.Alarms;

/** What other parts of the app must undo before the data is deleted. */
final class CleanupHooks {
    private CleanupHooks() {}

    static void beforeDelete(Context app) {
        Alarms.cancelAll(app);
        PushSetup.stop();
        ModelRuntime.closeAll(app);
    }
}
