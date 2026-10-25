package com.careloop.patient.ui.you;

import android.app.Application;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.careloop.patient.CareLoopApp;
import com.careloop.patient.Config;
import com.careloop.patient.Prefs;
import com.careloop.patient.core.plan.CarePlan;
import com.careloop.patient.core.sync.CallOutcome;
import com.careloop.patient.crypto.TokenStore;
import com.careloop.patient.data.LocalStore;
import com.careloop.patient.net.ApiException;
import com.careloop.patient.net.ApiProvider;
import com.careloop.patient.net.PatientAuth;
import com.careloop.patient.privacy.Cleanup;
import com.careloop.patient.sync.WorkScheduler;

public class YouViewModel extends AndroidViewModel {
    private final MutableLiveData<CarePlan> plan = new MutableLiveData<>();
    private final MutableLiveData<Boolean> stopping = new MutableLiveData<>(false);
    private final MutableLiveData<Boolean> stopped = new MutableLiveData<>(false);

    public YouViewModel(@NonNull Application app) { super(app); }

    public LiveData<CarePlan> plan() { return plan; }
    public LiveData<Boolean> stopping() { return stopping; }
    public LiveData<Boolean> stopped() { return stopped; }

    public void load() {
        Application app = getApplication();
        CareLoopApp.db(() -> plan.postValue(LocalStore.get(app).carePlan()));
    }

    /**
     * Endpoint 13. After a 204, or when the call fails, everything local is deleted. A failed call is tried
     * once more later, with the token kept under its own key for that one try.
     */
    public void stopSharing() {
        Boolean busy = stopping.getValue();
        if (busy != null && busy) return;
        stopping.setValue(true);
        Application app = getApplication();
        CareLoopApp.net(() -> {
            String token = PatientAuth.token(app);
            boolean done = token == null;
            if (token != null) {
                try {
                    ApiProvider.get(app).stopSharing(token);
                    done = true;
                } catch (ApiException e) {
                    int o = e.outcome();
                    // Already ended, or a token the API no longer knows: nothing left to stop.
                    done = o == CallOutcome.ENDED || o == CallOutcome.ENROLL_AGAIN || o == CallOutcome.DROP;
                    Log.w(Config.TAG, "stop sharing failed: " + e.brief());
                }
            }
            if (!done) TokenStore.keepForStopRetry(app, token);
            Cleanup.run(app, Prefs.ENDED_STOPPED);
            if (!done) WorkScheduler.stopRetry(app);
            stopped.postValue(true);
        });
    }
}
