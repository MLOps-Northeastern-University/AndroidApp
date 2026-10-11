package com.careloop.patient.ui.meds;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.careloop.patient.CareLoopApp;
import com.careloop.patient.core.dose.Dose;
import com.careloop.patient.core.plan.CarePlan;
import com.careloop.patient.data.LocalStore;
import com.careloop.patient.reminders.Alarms;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

public class MedicinesViewModel extends AndroidViewModel {
    public static final class Day {
        public final LocalDate date;
        public final int taken;
        public final int total;
        public final List<LocalStore.DoseEntry> doses;
        Day(LocalDate date, int taken, int total, List<LocalStore.DoseEntry> doses) {
            this.date = date;
            this.taken = taken;
            this.total = total;
            this.doses = doses;
        }
    }

    public static final class State {
        public CarePlan plan;
        public List<LocalStore.DoseEntry> today = new ArrayList<>();
        public List<Day> history = new ArrayList<>();
        public boolean changed;
    }

    private final MutableLiveData<State> state = new MutableLiveData<>();

    public MedicinesViewModel(@NonNull Application app) { super(app); }

    public LiveData<State> state() { return state; }

    public void load() {
        Application app = getApplication();
        CareLoopApp.db(() -> {
            LocalStore store = LocalStore.get(app);
            State s = new State();
            s.plan = store.carePlan();
            if (s.plan == null) return;
            ZoneId zone = ZoneId.systemDefault();
            LocalDate today = LocalDate.now(zone);
            s.today = store.doses(today.atStartOfDay(zone).toInstant(), today.plusDays(1).atStartOfDay(zone).toInstant());
            for (int i = 1; i <= 7; i++) {
                LocalDate d = today.minusDays(i);
                List<LocalStore.DoseEntry> list = store.doses(d.atStartOfDay(zone).toInstant(), d.plusDays(1).atStartOfDay(zone).toInstant());
                if (list.isEmpty()) continue;
                int taken = 0;
                for (LocalStore.DoseEntry e : list) if (Dose.TAKEN.equals(e.status)) taken++;
                s.history.add(new Day(d, taken, list.size(), list));
            }
            s.changed = store.medicinesChanged();
            state.postValue(s);
        });
    }

    /** The patient moved a reminder. The dose keeps its slot; only the alarm moves. */
    public void reminderChanged() {
        Application app = getApplication();
        CareLoopApp.io(() -> Alarms.rescheduleDoses(app));
    }
}
