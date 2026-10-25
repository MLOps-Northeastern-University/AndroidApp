package com.careloop.patient.net;

import android.annotation.SuppressLint;
import android.content.Context;

import com.careloop.patient.BuildConfig;

/** API mode comes from the build: "fake" (default, offline demo server) or "http" with careloopApiBaseUrl. */
public final class ApiProvider {
    private ApiProvider() {}

    private static CareLoopApi instance;
    @SuppressLint("StaticFieldLeak")   // holds the application context only
    private static FakeServer fake;

    public static synchronized CareLoopApi get(Context ctx) {
        if (instance == null) {
            Transport t;
            if (isFake()) {
                fake = new FakeServer(ctx.getApplicationContext());
                t = fake;
            } else {
                t = new HttpTransport(BuildConfig.API_BASE_URL);
            }
            instance = new CareLoopApi(t, BuildConfig.VERSION_NAME);
            Context app = ctx.getApplicationContext();
            if (!isFake()) instance.setTokenRefresher(() -> PatientAuth.refreshed(app));
        }
        return instance;
    }

    public static boolean isFake() { return !"http".equals(BuildConfig.API_MODE); }

    /** The in-process demo server, or null in http mode. */
    public static synchronized FakeServer fake(Context ctx) {
        get(ctx);
        return fake;
    }
}
