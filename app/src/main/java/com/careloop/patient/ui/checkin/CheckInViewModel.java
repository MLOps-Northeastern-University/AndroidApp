package com.careloop.patient.ui.checkin;

import android.app.Application;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.careloop.patient.Config;
import com.careloop.patient.CareLoopApp;
import com.careloop.patient.Prefs;
import com.careloop.patient.core.CheckInTriage;
import com.careloop.patient.crypto.VaultException;
import com.careloop.patient.data.CarePlan;
import com.careloop.patient.data.RecoveryRepository;
import com.careloop.patient.sync.WorkScheduler;

import java.util.LinkedHashMap;
import java.util.Map;

public class CheckInViewModel extends AndroidViewModel {
    private final LiveData<CarePlan> plan;
    private final MutableLiveData<Integer> outcome = new MutableLiveData<>();
    /** Answers to the asked questions so far. Survives rotation. */
    private final LinkedHashMap<String, Integer> answers = new LinkedHashMap<>();
    private boolean voiceUsed;
    private boolean submitting;

    public CheckInViewModel(@NonNull Application app) {
        super(app);
        plan = RecoveryRepository.get(app).observeCarePlan();
    }

    public LiveData<CarePlan> plan() { return plan; }

    /** One of CheckInTriage.OUTCOME_*, posted after the answers are saved. */
    public LiveData<Integer> outcome() { return outcome; }

    public Map<String, Integer> answers() { return answers; }

    public void setAnswer(String id, int value, boolean fromVoice) {
        answers.put(id, value);
        if (fromVoice) voiceUsed = true;
    }

    public void clearAnswer(String id) { answers.remove(id); }

    public boolean voiceUsed() { return voiceUsed; }

    /** Mode is "voice" if any answer came from voice, else "tap". */
    public void submit(Map<String, Integer> asked, String mode) {
        if (submitting) return;
        submitting = true;
        Application app = getApplication();
        Map<String, Integer> copy = new LinkedHashMap<>(asked);
        CareLoopApp.io(() -> {
            int result = CheckInTriage.evaluate(copy);
            Map<String, Integer> upload = new LinkedHashMap<>(copy);
            for (String k : new String[] {"tired", "breath", "swelling", "incision"}) upload.putIfAbsent(k, 0);
            try {
                RecoveryRepository.get(app).insertCheckInSync(upload, mode, result);
                Prefs.get(app).setCheckInPending(false);
                WorkScheduler.enqueueUpload(app);
            } catch (VaultException e) {
                Log.w(Config.TAG, "check-in not saved: " + e.getClass().getSimpleName());
            }
            outcome.postValue(result);
        });
    }
}
