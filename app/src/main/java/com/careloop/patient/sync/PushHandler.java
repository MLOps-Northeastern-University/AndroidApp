package com.careloop.patient.sync;

import android.content.Context;
import android.util.Log;

import com.careloop.patient.CareLoopApp;
import com.careloop.patient.Config;
import com.careloop.patient.Prefs;
import com.careloop.patient.core.api.Push;

/**
 * A push only says what changed, never the details. Each type starts the matching part of a sync, which then
 * fetches the details with the patient token. Pushes can be late or lost; the periodic sync covers that.
 */
public final class PushHandler {
    private PushHandler() {}

    public static void handle(Context ctx, String type) {
        Context app = ctx.getApplicationContext();
        Prefs p = Prefs.get(app);
        if (!p.isEnrolled() || p.isEnded() || !Push.isKnown(type)) return;
        Log.i(Config.TAG, "push: " + type);
        switch (type) {
            case Push.CARE_PLAN_CHANGED:
            case Push.NEW_MESSAGE:
                WorkScheduler.syncNow(app, WorkScheduler.REASON_PUSH, false, false);
                break;
            case Push.MODEL_AVAILABLE:
                WorkScheduler.syncNow(app, WorkScheduler.REASON_PUSH, true, false);
                break;
            case Push.LAB_ADDED:
                WorkScheduler.syncNow(app, WorkScheduler.REASON_PUSH, false, true);
                break;
            case Push.CHECKIN_REQUESTED:
                PushActions.checkInRequested(app);
                break;
            case Push.ENROLLMENT_ENDED:
                // Confirmed with the API first: a late push for an earlier enrollment must not end this one.
                CareLoopApp.net(() -> {
                    int outcome = SyncEngine.confirmEnded(app);
                    if (outcome == SyncEngine.ENDED || outcome == SyncEngine.SIGNED_OUT) {
                        CareLoopApp.main(() -> CareLoopApp.notifyEnded(app));
                    } else if (outcome == SyncEngine.RETRY || outcome == SyncEngine.WAIT) {
                        WorkScheduler.sendWhenOnline(app, 0);   // the next sync gets the same answer
                    }
                });
                break;
            default:
                break;
        }
    }
}
