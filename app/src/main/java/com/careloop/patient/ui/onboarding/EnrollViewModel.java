package com.careloop.patient.ui.onboarding;

import android.app.Application;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.careloop.patient.CareLoopApp;
import com.careloop.patient.Config;
import com.careloop.patient.R;
import com.careloop.patient.core.api.ApiError;
import com.careloop.patient.core.api.Bodies;
import com.careloop.patient.core.plan.CarePlan;
import com.careloop.patient.net.ApiException;
import com.careloop.patient.sync.Enrollment;
import com.careloop.patient.sync.PlanApplier;

import org.json.JSONException;

/** The code in; a Firebase sign-in linked to the patient, and the care plan, out (sync.Enrollment). */
public class EnrollViewModel extends AndroidViewModel {
    public static final int IDLE = 0;
    public static final int LOADING = 1;
    public static final int SUCCESS = 2;
    public static final int ERROR = 3;

    private final MutableLiveData<Integer> state = new MutableLiveData<>(IDLE);
    private final MutableLiveData<Integer> errorRes = new MutableLiveData<>();

    public EnrollViewModel(@NonNull Application app) { super(app); }

    public LiveData<Integer> state() { return state; }
    public LiveData<Integer> errorRes() { return errorRes; }

    public void enroll(String code) {
        String normalized = Bodies.normalizeCode(code);
        if (normalized.isEmpty()) {
            errorRes.setValue(R.string.enroll_error_empty);
            state.setValue(ERROR);
            return;
        }
        Integer current = state.getValue();
        if (current != null && current == LOADING) return;
        state.setValue(LOADING);
        Application app = getApplication();
        CareLoopApp.net(() -> {
            try {
                CarePlan plan = Enrollment.run(app, normalized);
                PlanApplier.apply(app, null, plan);
                Log.i(Config.TAG, "enrolled: plan version " + plan.version + ", " + plan.packs.size() + " packs");
                state.postValue(SUCCESS);
            } catch (ApiException e) {
                Log.w(Config.TAG, "enroll failed: " + e.brief());
                if (ApiError.INVALID_CODE.equals(e.code) || e.status == 404) fail(R.string.enroll_error_code);
                else if (ApiError.ENROLLMENT_ENDED.equals(e.code)) fail(R.string.enroll_error_ended);
                else if (e.status == ApiException.NO_RESPONSE) fail(R.string.enroll_error_network);
                else fail(R.string.enroll_error_other);
            } catch (JSONException | RuntimeException e) {
                Log.w(Config.TAG, "enroll failed: " + e.getClass().getSimpleName());
                fail(R.string.enroll_error_other);
            }
        });
    }

    private void fail(int res) {
        errorRes.postValue(res);
        state.postValue(ERROR);
    }
}
