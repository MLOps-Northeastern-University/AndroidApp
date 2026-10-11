package com.mednova.patient.net;

import android.content.Context;

import com.mednova.patient.BuildConfig;

public final class ApiProvider {
    private ApiProvider() {}

    private static MednovaApi instance;

    public static synchronized MednovaApi get(Context ctx) {
        if (instance == null) {
            if ("http".equals(BuildConfig.API_MODE)) {
                instance = new HttpMednovaApi(BuildConfig.API_BASE_URL);
            } else {
                instance = new FakeMednovaApi(ctx.getApplicationContext());
            }
        }
        return instance;
    }
}
