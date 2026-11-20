package com.careloop.patient.ui.care;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.careloop.patient.CareLoopApp;
import com.careloop.patient.core.plan.Appointment;
import com.careloop.patient.core.plan.CarePlan;
import com.careloop.patient.data.LocalStore;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

public class CareViewModel extends AndroidViewModel {
    public static final class State {
        public CarePlan plan;
        public List<Appointment> upcoming = new ArrayList<>();
        /** Cancelled ones still ahead, so the patient sees what changed. */
        public List<Appointment> cancelled = new ArrayList<>();
        public List<LocalStore.RequestEntry> requests = new ArrayList<>();
    }

    private final MutableLiveData<State> state = new MutableLiveData<>();

    public CareViewModel(@NonNull Application app) { super(app); }

    public LiveData<State> state() { return state; }

    public void load() {
        Application app = getApplication();
        CareLoopApp.db(() -> {
            LocalStore store = LocalStore.get(app);
            State s = new State();
            s.plan = store.carePlan();
            if (s.plan == null) return;
            Instant now = Instant.now();
            s.upcoming = s.plan.upcoming(now);
            for (Appointment a : s.plan.appointments) {
                if (a.isCancelled() && a.start != null && a.start.isAfter(now)) s.cancelled.add(a);
            }
            s.requests = store.requests();
            state.postValue(s);
        });
    }
}
