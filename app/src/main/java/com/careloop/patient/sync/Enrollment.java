package com.careloop.patient.sync;

import android.content.Context;
import android.util.Log;

import com.careloop.patient.Config;
import com.careloop.patient.Prefs;
import com.careloop.patient.core.api.ApiError;
import com.careloop.patient.core.plan.CarePlan;
import com.careloop.patient.core.plan.Monitoring;
import com.careloop.patient.data.LocalStore;
import com.careloop.patient.net.ApiException;
import com.careloop.patient.net.ApiProvider;
import com.careloop.patient.net.CareLoopApi;
import com.careloop.patient.net.PatientAuth;

import org.json.JSONException;

import java.time.LocalDate;

/**
 * What happens when the patient enters the code: sign in (PatientAuth), endpoint 1 with the code, then the first
 * care plan (endpoint 2), since the Backend's enroll answer holds none. The sign-in and the plan are saved only
 * when the plan is good and monitoring has not ended. Blocking.
 */
public final class Enrollment {
    private Enrollment() {}

    /** The saved plan. Throws ApiException with ENROLLMENT_ENDED when the plan's window is already over. */
    public static CarePlan run(Context ctx, String code) throws ApiException, JSONException {
        Context app = ctx.getApplicationContext();
        CareLoopApi api = ApiProvider.get(app);
        String token = PatientAuth.signIn(app);
        try {
            api.enroll(token, code);
        } catch (ApiException e) {
            // This sign-in is linked to a patient already (enroll went through before, then the app stopped):
            // the plan below is that patient's.
            if (!ApiError.ALREADY_ENROLLED.equals(e.code)) throw e;
            Log.i(Config.TAG, "enroll: sign-in already linked");
        }
        CareLoopApi.Fetched f = api.getCarePlan(token, null);
        CarePlan plan = CarePlan.parse(f.body);
        if (plan.monitoring.state(LocalDate.now()) == Monitoring.STATE_ENDED) {
            throw new ApiException(403, ApiError.ENROLLMENT_ENDED, "monitoring ended", -1);
        }
        PatientAuth.enrolled(app, token);
        LocalStore.get(app).saveCarePlan(f.body, f.etag);
        Prefs.get(app).setEnrolled(plan.monitoring.startDate, plan.monitoring.endDate);
        com.careloop.patient.privacy.EndSummary.clear(app);
        return plan;
    }
}
