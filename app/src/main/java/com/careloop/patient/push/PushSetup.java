package com.careloop.patient.push;

import android.content.Context;
import android.util.Log;

import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.messaging.FirebaseMessaging;
import com.careloop.patient.BuildConfig;
import com.careloop.patient.CareLoopApp;
import com.careloop.patient.Config;
import com.careloop.patient.data.LocalStore;

/**
 * Firebase Cloud Messaging, set up by hand from build config values so no google-services.json is needed.
 * Push stays off until careloopFirebaseAppId and the other three values are set; the periodic sync covers
 * everything a push would start, only slower. The token is created only after enroll.
 */
public final class PushSetup {
    private PushSetup() {}

    public static final String STATE_PUSH_TOKEN_PENDING = "push_token_pending";

    public static boolean isConfigured() {
        return !BuildConfig.FIREBASE_APP_ID.isEmpty() && !BuildConfig.FIREBASE_API_KEY.isEmpty()
                && !BuildConfig.FIREBASE_PROJECT_ID.isEmpty() && !BuildConfig.FIREBASE_SENDER_ID.isEmpty();
    }

    /** Called from CareLoopApp.onCreate. */
    public static void init(Context ctx) {
        if (!isConfigured() || !FirebaseApp.getApps(ctx).isEmpty()) return;
        FirebaseOptions options = new FirebaseOptions.Builder()
                .setApplicationId(BuildConfig.FIREBASE_APP_ID)
                .setApiKey(BuildConfig.FIREBASE_API_KEY)
                .setProjectId(BuildConfig.FIREBASE_PROJECT_ID)
                .setGcmSenderId(BuildConfig.FIREBASE_SENDER_ID)
                .build();
        FirebaseApp.initializeApp(ctx, options);
    }

    /** After enroll: turn on FCM and queue the token for endpoint 4. */
    public static void start(Context ctx) {
        if (!isConfigured()) return;
        Context app = ctx.getApplicationContext();
        FirebaseMessaging fm = FirebaseMessaging.getInstance();
        fm.setAutoInitEnabled(true);
        fm.getToken()
                .addOnSuccessListener(token -> CareLoopApp.db(() -> saveToken(app, token)))
                .addOnFailureListener(e -> Log.w(Config.TAG, "push token failed: " + e.getClass().getSimpleName()));
    }

    /** Saves a new FCM token to send at the next sync. The token is not health data. */
    public static void saveToken(Context app, String token) {
        LocalStore store = LocalStore.get(app);
        if (token == null || token.equals(store.state(LocalStore.STATE_PUSH_TOKEN_SENT))) return;
        store.setState(STATE_PUSH_TOKEN_PENDING, token);
    }

    /** At Stop sharing or the end of monitoring: the old token must not wake this phone again. */
    public static void stop() {
        if (!isConfigured()) return;
        try {
            FirebaseMessaging fm = FirebaseMessaging.getInstance();
            fm.setAutoInitEnabled(false);
            fm.deleteToken();
        } catch (RuntimeException e) {
            Log.w(Config.TAG, "push stop failed: " + e.getClass().getSimpleName());
        }
    }
}
