package com.mednova.patient.ui.onboarding;

import android.app.Application;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.mednova.patient.Config;
import com.mednova.patient.MednovaApp;
import com.mednova.patient.Prefs;
import com.mednova.patient.R;
import com.mednova.patient.crypto.VaultCipher;
import com.mednova.patient.data.CarePlan;
import com.mednova.patient.data.RecoveryRepository;
import com.mednova.patient.net.ApiException;
import com.mednova.patient.net.ApiProvider;
import com.mednova.patient.net.EnrollResult;

public class EnrollViewModel extends AndroidViewModel {
    public static final int IDLE = 0;
    public static final int LOADING = 1;
    public static final int SUCCESS = 2;
    public static final int ERROR = 3;

    private final MutableLiveData<Integer> state = new MutableLiveData<>(IDLE);
    private final MutableLiveData<Integer> errorRes = new MutableLiveData<>();
    private final MutableLiveData<CarePlan> plan = new MutableLiveData<>();

    public EnrollViewModel(@NonNull Application app) {
        super(app);
    }

    public LiveData<Integer> state() { return state; }
    public LiveData<Integer> errorRes() { return errorRes; }
    public LiveData<CarePlan> plan() { return plan; }

    /** Returns false (and calls nothing) when the code is blank. */
    public boolean enroll(String code) {
        String trimmed = code == null ? "" : code.trim();
        if (trimmed.isEmpty()) {
            errorRes.setValue(R.string.enroll_error_empty);
            state.setValue(ERROR);
            return false;
        }
        Integer current = state.getValue();
        if (current != null && current == LOADING) return true;
        state.setValue(LOADING);
        Application app = getApplication();
        MednovaApp.io(() -> {
            try {
                EnrollResult r = ApiProvider.get(app).enroll(trimmed);
                VaultCipher.createKeyIfMissing();
                RecoveryRepository.get(app).saveCarePlanSync(r.carePlan);
                Prefs p = Prefs.get(app);
                p.setEnrollmentId(r.enrollmentId);
                p.setDischargeDate(r.carePlan.dischargeDate);
                p.setWindowDays(r.carePlan.windowDays);
                plan.postValue(r.carePlan);
                state.postValue(SUCCESS);
            } catch (ApiException e) {
                Log.w(Config.TAG, "enroll failed: " + e.code);
                errorRes.postValue(e.code == 404 ? R.string.enroll_error_invalid : R.string.enroll_error_network);
                state.postValue(ERROR);
            } catch (RuntimeException e) {
                Log.w(Config.TAG, "enroll failed: " + e.getClass().getSimpleName());
                errorRes.postValue(R.string.enroll_error_network);
                state.postValue(ERROR);
            }
        });
        return true;
    }
}
