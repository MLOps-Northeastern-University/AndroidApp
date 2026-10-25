package com.careloop.patient.profile;

import android.content.Context;
import android.util.Log;

import com.careloop.patient.Config;
import com.careloop.patient.core.json.Js;
import com.careloop.patient.core.plan.Patient;
import com.careloop.patient.core.sync.CallOutcome;
import com.careloop.patient.data.LocalStore;
import com.careloop.patient.net.ApiException;
import com.careloop.patient.net.ApiProvider;
import com.careloop.patient.net.PatientAuth;
import com.careloop.patient.privacy.Cleanup;
import com.careloop.patient.Prefs;
import com.careloop.patient.sync.WorkScheduler;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.Objects;

/** Endpoint 3: the patient's preferred name, phone, and email. Needs a network; nothing is queued. */
public final class Profile {
    private Profile() {}

    public static final int SAVED = 0;
    public static final int NOTHING = 1;
    public static final int OFFLINE = 2;
    public static final int INVALID = 3;
    public static final int FAILED = 4;
    public static final int ENDED = 5;

    /** Blocking. Sends only the fields that changed. Empty text means "not set". */
    public static int save(Context ctx, String preferredName, String phone, String email) {
        Context app = ctx.getApplicationContext();
        LocalStore store = LocalStore.get(app);
        Patient now = store.carePlan() == null ? null : store.carePlan().patient;
        String token = PatientAuth.token(app);
        if (now == null || token == null) return FAILED;
        try {
            JSONObject body = new JSONObject();
            putIfChanged(body, "preferred_name", now.preferredName, preferredName);
            putIfChanged(body, "phone", now.phone, phone);
            putIfChanged(body, "email", now.email, email);
            if (body.length() == 0) return NOTHING;
            JSONObject resp = ApiProvider.get(app).patchProfile(token, body);
            JSONObject patient = Js.obj(resp, "patient");
            if (patient != null) store.updatePatient(patient);
            WorkScheduler.syncNow(app, WorkScheduler.REASON_ACTION, false, false);
            Log.i(Config.TAG, "profile saved: " + body.length() + " fields");
            return SAVED;
        } catch (JSONException e) {
            return FAILED;
        } catch (ApiException e) {
            Log.w(Config.TAG, "profile failed: " + e.brief());
            switch (e.outcome()) {
                case CallOutcome.RETRY:
                case CallOutcome.WAIT:
                    return OFFLINE;
                case CallOutcome.DROP:
                    return e.status == 422 ? INVALID : FAILED;
                case CallOutcome.ENDED:
                    Cleanup.run(app, Prefs.ENDED_BY_CARE_TEAM);
                    return ENDED;
                case CallOutcome.ENROLL_AGAIN:
                    Cleanup.run(app, Prefs.ENDED_SIGNED_OUT);
                    return ENDED;
                default:
                    return FAILED;
            }
        }
    }

    private static void putIfChanged(JSONObject body, String key, String before, String after) throws JSONException {
        String b = before == null || before.trim().isEmpty() ? null : before.trim();
        String a = after == null || after.trim().isEmpty() ? null : after.trim();
        if (!Objects.equals(a, b)) body.put(key, a == null ? JSONObject.NULL : a);
    }

    /** A light check before sending; the API validates again (422 VALIDATION_FAILED). */
    public static boolean looksValid(String phone, String email) {
        boolean phoneOk = phone == null || phone.trim().isEmpty() || phone.replaceAll("[^0-9]", "").length() >= 7;
        boolean emailOk = email == null || email.trim().isEmpty() || android.util.Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches();
        return phoneOk && emailOk;
    }
}
