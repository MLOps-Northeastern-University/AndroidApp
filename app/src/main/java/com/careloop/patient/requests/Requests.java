package com.careloop.patient.requests;

import android.content.Context;
import android.util.Log;

import com.careloop.patient.CareLoopApp;
import com.careloop.patient.Config;
import com.careloop.patient.core.api.PatientRequest;
import com.careloop.patient.core.reading.ClientIds;
import com.careloop.patient.core.sync.Outbox;
import com.careloop.patient.data.LocalStore;
import com.careloop.patient.sync.WorkScheduler;

import org.json.JSONException;
import org.json.JSONObject;

import java.time.Instant;
import java.util.List;

/** Requests to the care team (endpoint 9): saved locally and to the outbox first, then sent. */
public final class Requests {
    private Requests() {}

    /** Blocking. Throws IllegalArgumentException when the reason or times break the contract's limits. */
    public static void create(Context ctx, String type, String reason, List<Instant> preferredTimes) {
        Context app = ctx.getApplicationContext();
        LocalStore store = LocalStore.get(app);
        String clientId = ClientIds.random();
        try {
            JSONObject body = PatientRequest.createBody(clientId, type, reason, preferredTimes);
            store.addLocalRequest(body, Instant.now());
            store.enqueue(Outbox.REQUEST, clientId, body);
        } catch (JSONException e) {
            throw new IllegalArgumentException(e);
        }
        Log.i(Config.TAG, "request saved: " + type);
        WorkScheduler.syncNow(app, WorkScheduler.REASON_ACTION, false, false);
        CareLoopApp.notifyChanged();
    }
}
