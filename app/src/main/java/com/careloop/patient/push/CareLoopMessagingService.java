package com.careloop.patient.push;

import android.util.Log;

import androidx.annotation.NonNull;

import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;
import com.careloop.patient.CareLoopApp;
import com.careloop.patient.Config;
import com.careloop.patient.Prefs;
import com.careloop.patient.sync.PushHandler;
import com.careloop.patient.sync.WorkScheduler;

/**
 * The only place the app "listens": FCM data messages with a type and nothing private. The payload is never
 * logged; the type alone says what to fetch.
 */
public final class CareLoopMessagingService extends FirebaseMessagingService {
    @Override
    public void onMessageReceived(@NonNull RemoteMessage message) {
        String type = message.getData().get("type");
        if (type == null) return;
        PushHandler.handle(getApplicationContext(), type);
    }

    @Override
    public void onNewToken(@NonNull String token) {
        Prefs p = Prefs.get(this);
        if (!p.isEnrolled() || p.isEnded()) return;
        CareLoopApp.db(() -> {
            PushSetup.saveToken(getApplicationContext(), token);
            WorkScheduler.syncNow(getApplicationContext(), WorkScheduler.REASON_ACTION, false, false);
        });
        Log.i(Config.TAG, "push token changed");
    }
}
