package com.careloop.patient.net;

import android.content.Context;

import com.careloop.patient.BuildConfig;

public final class ApiProvider {
    private ApiProvider() {}

    private static CareLoopApi instance;

    public static synchronized CareLoopApi get(Context ctx) {
        if (instance == null) {
            if ("http".equals(BuildConfig.API_MODE)) {
                instance = new HttpCareLoopApi(BuildConfig.API_BASE_URL);
            } else {
                instance = new FakeCareLoopApi(ctx.getApplicationContext());
            }
        }
        return instance;
    }
}
