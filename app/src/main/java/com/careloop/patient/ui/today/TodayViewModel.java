package com.careloop.patient.ui.today;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.careloop.patient.CareLoopApp;
import com.careloop.patient.Prefs;
import com.careloop.patient.core.plan.CarePlan;
import com.careloop.patient.core.reading.DataCheck;
import com.careloop.patient.data.LocalStore;
import com.careloop.patient.health.DataCheckProbe;

import com.careloop.patient.Config;
import com.careloop.patient.checkin.CheckIns;
import com.careloop.patient.core.plan.Appointment;
import com.careloop.patient.core.reading.Metric;
import com.careloop.patient.core.reading.Reading;
import com.careloop.patient.core.summary.DaySummary;
import com.careloop.patient.core.summary.SleepSummary;
import com.careloop.patient.core.pack.CheckInResponse;
import com.careloop.patient.watch.WatchChunks;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Collections;
import java.util.List;

public class TodayViewModel extends AndroidViewModel {
    public static final class State {
        public CarePlan plan;
        public long lastSyncMs;
        public boolean lastSyncOk;
        public int waiting;
        public List<DataCheck.Problem> problems = Collections.emptyList();
        public List<LocalStore.DoseEntry> dosesToday = Collections.emptyList();
        public boolean medicinesChanged;
        public boolean checkInAsked;
        public boolean checkInDone;
        public LocalTime checkInTime;
        /** The movement check-in, or null when the plan has none or monitoring is not on today. */
        public com.careloop.patient.core.pack.QuickCheckIn quick;
        /** A demo replay is on: it answers the check-ins itself, so none is asked. */
        public boolean demoReplay;
        public Instant quickHour;          // the hour it asks about now
        public boolean quickAnswered;      // and that hour is told already
        public List<LocalStore.MessageEntry> messages = Collections.emptyList();
        public SleepSummary sleep;   // null when there is no session from last night, or sleep is not in the plan
        public DaySummary day;       // null when neither heart rate nor steps is in the plan
        public Appointment nextAppointment;
        /** The newest blood sugar, blood pressure, and weight in the plan, in that order (8 days at most). */
        public List<Reading> latest = Collections.emptyList();
        public boolean watch;            // the plan records the watch's wrist movement
        public int watchWornMinutes;     // today
        public Instant watchLastEnd;     // the newest chunk's end, or null
        /** Demo mode: the replayed demo patient stands in for the watch ("Demo watch: COPS-41 ..."), else null. */
        public String demoWatch;
    }

    private final MutableLiveData<State> state = new MutableLiveData<>();

    public TodayViewModel(@NonNull Application app) { super(app); }

    public LiveData<State> state() { return state; }

    /** Reads the cache only; the screen works offline. */
    public void load() {
        Application app = getApplication();
        CareLoopApp.io(() -> {
            LocalStore store = LocalStore.get(app);
            State s = new State();
            s.plan = store.carePlan();
            if (s.plan == null) return;
            Prefs p = Prefs.get(app);
            s.lastSyncMs = p.lastSyncMs();
            s.lastSyncOk = p.lastSyncOk();
            s.waiting = store.outboxCount();
            s.problems = DataCheckProbe.run(app, s.plan);
            ZoneId zone = ZoneId.systemDefault();
            LocalDate today = LocalDate.now(zone);
            s.dosesToday = store.doses(today.atStartOfDay(zone).toInstant(), today.plusDays(1).atStartOfDay(zone).toInstant());
            s.medicinesChanged = store.medicinesChanged();
            s.checkInAsked = CheckInResponse.TRIGGER_CARE_TEAM.equals(p.pendingCheckInTrigger());
            s.checkInDone = CheckIns.doneToday(app) && !s.checkInAsked;
            s.checkInTime = CheckIns.dailyTime(s.plan);
            s.demoReplay = com.careloop.patient.debugtools.DemoMode.isReplaying(app);
            if (!s.demoReplay && s.plan.monitoring.state(today) == com.careloop.patient.core.plan.Monitoring.STATE_ACTIVE) {
                s.quick = com.careloop.patient.checkin.QuickCheckIns.of(s.plan);
            }
            s.quickHour = com.careloop.patient.checkin.QuickCheckIns.hourNow();
            s.quickAnswered = com.careloop.patient.checkin.QuickCheckIns.answered(app, s.quickHour);
            Instant now = Instant.now();
            List<Appointment> upcoming = s.plan.upcoming(now);
            s.nextAppointment = upcoming.isEmpty() ? null : upcoming.get(0);
            List<Reading> recent = store.readingsSince(now.minus(Duration.ofDays(Config.LOCAL_READING_DAYS)));
            if (s.plan.metrics().contains(Metric.SLEEP_SESSION)) s.sleep = SleepSummary.latest(recent, now);
            s.latest = newest(recent, s.plan.metrics());
            if (s.plan.metrics().contains(Metric.HEART_RATE) || s.plan.metrics().contains(Metric.STEPS)) {
                s.day = DaySummary.of(recent, now, zone);
            }
            s.demoWatch = com.careloop.patient.debugtools.DemoMode.watchLine(app);   // release: always null
            s.watch = s.plan.wantsWatch() || s.demoWatch != null;
            if (s.watch) {
                s.watchWornMinutes = WatchChunks.wornMinutesOn(app, today);
                s.watchLastEnd = WatchChunks.lastChunkEnd(app);
            }
            // The care team's two newest, newest first (the patient's own replies stay in Messages).
            List<LocalStore.MessageEntry> all = store.messages();
            List<LocalStore.MessageEntry> fromTeam = new java.util.ArrayList<>();
            for (int i = all.size() - 1; i >= 0 && fromTeam.size() < 2; i--) {
                if (!all.get(i).message.fromPatient()) fromTeam.add(all.get(i));
            }
            s.messages = fromTeam;
            state.postValue(s);
        });
    }

    private static final List<String> LATEST = java.util.Arrays.asList(Metric.BLOOD_GLUCOSE, Metric.BLOOD_PRESSURE, Metric.WEIGHT);

    static List<Reading> newest(List<Reading> recent, java.util.Set<String> metrics) {
        List<Reading> out = new java.util.ArrayList<>();
        for (String m : LATEST) {
            if (!metrics.contains(m)) continue;
            Reading best = null;
            for (Reading r : recent) if (m.equals(r.metric) && (best == null || r.time.isAfter(best.time))) best = r;
            if (best != null) out.add(best);
        }
        return out;
    }
}
