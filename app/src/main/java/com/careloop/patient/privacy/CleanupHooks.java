package com.careloop.patient.privacy;

import android.content.Context;

/** What other parts of the app must undo before the data is deleted. */
final class CleanupHooks {
    private CleanupHooks() {}

    static void beforeDelete(Context app) {
        // Filled in as alarms and other system state are added.
    }
}
