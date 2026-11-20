package com.careloop.patient.reminders;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import com.careloop.patient.CareLoopApp;
import com.careloop.patient.Config;
import com.careloop.patient.Prefs;
import com.careloop.patient.checkin.QuickCheckIns;
import com.careloop.patient.core.pack.CheckInResponse;
import com.careloop.patient.core.pack.QuickCheckIn;
import com.careloop.patient.data.LocalStore;

import java.time.Instant;

/** Good pressed on a movement prompt: the hour it asked about was good. Saved without opening the app. */
public final class QuickCheckInReceiver extends BroadcastReceiver {
    public static final String ACTION_GOOD = "com.careloop.patient.QUICK_GOOD";

    @Override
    public void onReceive(Context context, Intent intent) {
        Prefs p = Prefs.get(context);
        if (!p.isEnrolled() || p.isEnded() || !ACTION_GOOD.equals(intent.getAction())) return;
        long ms = intent.getLongExtra(Config.EXTRA_QUICK_HOUR, 0L);
        String trigger = intent.getStringExtra(Config.EXTRA_QUICK_TRIGGER);
        if (ms == 0L) return;
        Context app = context.getApplicationContext();
        PendingResult pr = goAsync();
        CareLoopApp.io(() -> {
            try {
                QuickCheckIn quick = QuickCheckIns.of(LocalStore.get(app).carePlan());
                if (quick == null) return;
                QuickCheckIn.Reply r = new QuickCheckIn.Reply();
                r.movement = 0;
                QuickCheckIns.submit(app, quick, quick.answers(r), Instant.ofEpochMilli(ms),
                        trigger == null ? CheckInResponse.TRIGGER_PROMPT : trigger);
                CareLoopApp.notifyChanged();
            } finally {
                pr.finish();
            }
        });
    }
}
