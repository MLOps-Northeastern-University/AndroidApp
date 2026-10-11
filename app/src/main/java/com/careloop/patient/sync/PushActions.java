package com.careloop.patient.sync;

import android.content.Context;

import com.careloop.patient.checkin.CheckIns;
import com.careloop.patient.notify.Notifications;

/** Push types that act on the phone right away, without a fetch. */
final class PushActions {
    private PushActions() {}

    static void checkInRequested(Context app) {
        CheckIns.markRequested(app);
        Notifications.showCheckIn(app, true);
        WorkScheduler.syncNow(app, WorkScheduler.REASON_PUSH, false, false);
    }
}
