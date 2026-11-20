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
import com.careloop.patient.meds.Medicines;
import com.careloop.patient.reminders.Alarms;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

public class MedicinesViewModel extends AndroidViewModel {
    /** Taken within this of its time counts as on time, as Careportal's dose adherence counts it. */
    public static final Duration ON_TIME = Duration.ofMinutes(60);

    /** One day of the week strip: its doses, and how many of those already due were taken on time. */
    public static final class Day {
        public final LocalDate date;
        public final int due;        // doses whose time has come
        public final int onTime;     // of those, taken within ON_TIME of their time
        public final int taken;      // of those, taken at all
        public final List<LocalStore.DoseEntry> doses;
        public final List<Medicines.Extra> extras;
        Day(LocalDate date, int due, int onTime, int taken, List<LocalStore.DoseEntry> doses, List<Medicines.Extra> extras) {
            this.date = date;
            this.due = due;
            this.onTime = onTime;
            this.taken = taken;
            this.doses = doses;
            this.extras = extras;
        }
        public boolean allOnTime() { return due > 0 && onTime == due; }
    }

    public static final class State {
        public CarePlan plan;
        public List<LocalStore.DoseEntry> today = new ArrayList<>();
        public List<Medicines.Extra> extrasToday = new ArrayList<>();
        public List<Day> week = new ArrayList<>();   // the 7 days ending today, oldest first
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
            Instant now = Instant.now();
            for (int i = 6; i >= 0; i--) {
                LocalDate d = today.minusDays(i);
                Instant from = d.atStartOfDay(zone).toInstant(), to = d.plusDays(1).atStartOfDay(zone).toInstant();
                List<LocalStore.DoseEntry> doses = store.doses(from, to);
                int due = 0, onTime = 0, taken = 0;
                for (LocalStore.DoseEntry e : doses) {
                    if (e.dose.scheduledFor.isAfter(now)) continue;
                    due++;
                    if (!Dose.TAKEN.equals(e.status)) continue;
                    taken++;
                    Instant at = e.takenAt != null ? e.takenAt : e.recordedAt;
                    if (at != null && Duration.between(e.dose.scheduledFor, at).abs().compareTo(ON_TIME) <= 0) onTime++;
                }
                List<Medicines.Extra> extras = Medicines.extras(store, from, to);
                s.week.add(new Day(d, due, onTime, taken, doses, extras));
                if (i == 0) {
                    s.today = doses;
                    s.extrasToday = extras;
                }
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
