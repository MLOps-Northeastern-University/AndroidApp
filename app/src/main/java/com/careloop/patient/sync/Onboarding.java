package com.careloop.patient.sync;

import android.content.Context;

import com.careloop.patient.push.PushSetup;

/** What starts once the patient finished onboarding: the periodic sync and a first sync now. */
public final class Onboarding {
    private Onboarding() {}

    public static void finished(Context app) {
        PushSetup.start(app);
        WorkScheduler.ensurePeriodic(app);
        WorkScheduler.syncNow(app, WorkScheduler.REASON_OPEN, true, true);
    }
}
