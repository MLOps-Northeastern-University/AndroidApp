package com.careloop.patient.ui.care;

import android.app.Application;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MediatorLiveData;
import androidx.lifecycle.MutableLiveData;

import com.careloop.patient.BuildConfig;
import com.careloop.patient.Config;
import com.careloop.patient.CareLoopApp;
import com.careloop.patient.Prefs;
import com.careloop.patient.R;
import com.careloop.patient.core.AdherenceRules;
import com.careloop.patient.core.FhirMedicationParser;
import com.careloop.patient.core.Medication;
import com.careloop.patient.core.RecoveryWindow;
import com.careloop.patient.core.ReminderPlan;
import com.careloop.patient.crypto.VaultException;
import com.careloop.patient.data.Appointment;
import com.careloop.patient.data.CarePlan;
import com.careloop.patient.data.GuideSection;
import com.careloop.patient.data.RecoveryRepository;
import com.careloop.patient.health.HealthConnectGateway;
import com.careloop.patient.notify.Notifications;
import com.careloop.patient.privacy.WindowGuard;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class CareViewModel extends AndroidViewModel {

    public static final class CareState {
        public String todayTitle;
        public List<DoseRowAdapter.Row> rows = new ArrayList<>();
        public List<String> asNeeded = new ArrayList<>();
        public String weekText;
        public List<Appointment> visits = new ArrayList<>();
        public List<GuideSection> guide = new ArrayList<>();
        public String careTeamName = "";
        public String nurseLinePhone;
        public String nurseLineHours;
    }

    public static final class MedsList {
        public List<Medication> meds = Collections.emptyList();
        public int sourceRes;
    }

    private final LiveData<CarePlan> plan;
    private final LiveData<List<AdherenceRules.DoseRecord>> doses;
    private final MutableLiveData<Long> tick = new MutableLiveData<>(0L);
    private final MediatorLiveData<CareState> state = new MediatorLiveData<>();
    private final MutableLiveData<MedsList> medsList = new MutableLiveData<>();

    public CareViewModel(@NonNull Application app) {
        super(app);
        RecoveryRepository repo = RecoveryRepository.get(app);
        LocalDate today = LocalDate.now();
        plan = repo.observeCarePlan();
        doses = repo.observeDoses(today.minusDays(6), today);
        state.addSource(plan, p -> recompute());
        state.addSource(doses, d -> recompute());
        state.addSource(tick, t -> recompute());
        loadMedicineList();
    }

    public LiveData<CareState> state() { return state; }
    public LiveData<MedsList> medsList() { return medsList; }
    public LiveData<CarePlan> plan() { return plan; }

    public void bump() {
        Long t = tick.getValue();
        tick.setValue(t == null ? 1L : t + 1L);
    }

    /** v1 Medicines logic: FHIR records from Health Connect when present, otherwise the care plan list. */
    private void loadMedicineList() {
        Application app = getApplication();
        CareLoopApp.io(() -> {
            MedsList m = new MedsList();
            try {
                List<String> fhir = new HealthConnectGateway(app).readMedicationFhirJson();
                if (!fhir.isEmpty()) {
                    m.meds = FhirMedicationParser.parse(fhir);
                    m.sourceRes = R.string.meds_source_hc;
                } else {
                    CarePlan p = RecoveryRepository.get(app).getCarePlanSync();
                    m.meds = p == null ? Collections.<Medication>emptyList() : p.medications;
                    m.sourceRes = "fake".equals(BuildConfig.API_MODE) ? R.string.meds_source_demo : R.string.meds_source_plan;
                }
            } catch (VaultException e) {
                Log.w(Config.TAG, "medicines unavailable: " + e.getClass().getSimpleName());
                m.sourceRes = R.string.meds_source_plan;
            }
            medsList.postValue(m);
        });
    }

    private void recompute() {
        CarePlan p = plan.getValue();
        if (p == null) return;
        List<AdherenceRules.DoseRecord> records = doses.getValue() == null
                ? Collections.<AdherenceRules.DoseRecord>emptyList() : new ArrayList<>(doses.getValue());
        Application app = getApplication();
        CareLoopApp.io(() -> {
            try {
                state.postValue(build(app, p, records, RecoveryRepository.get(app).getDoseTimesSync(LocalDate.now())));
            } catch (VaultException e) {
                Log.w(Config.TAG, "care state unavailable: " + e.getClass().getSimpleName());
            }
        });
    }

    static boolean isTaken(List<AdherenceRules.DoseRecord> records, LocalDate date, ReminderPlan.Dose d) {
        for (AdherenceRules.DoseRecord r : records) {
            if (r.date.equals(date) && r.slot.equals(d.slot) && r.medIndex == d.medIndex
                    && r.status == AdherenceRules.TAKEN) {
                return true;
            }
        }
        return false;
    }

    private static CareState build(Application app, CarePlan p, List<AdherenceRules.DoseRecord> records,
                                   Map<String, Long> doseTimes) {
        LocalDate today = LocalDate.now();
        Locale loc = Locale.getDefault();
        DateTimeFormatter hm = DateTimeFormatter.ofPattern("h:mm a", loc);
        Map<String, LocalTime> times = Prefs.get(app).getSlotTimes();
        CareState s = new CareState();
        s.careTeamName = p.careTeamName;
        s.nurseLinePhone = p.nurseLinePhone;
        s.nurseLineHours = p.nurseLineHours;
        s.todayTitle = app.getString(R.string.care_today_title,
                today.format(DateTimeFormatter.ofPattern("EEE MMM d", loc)));

        List<ReminderPlan.Dose> due = ReminderPlan.dosesFor(today, p.medications);
        for (String slot : ReminderPlan.SLOTS) {
            List<DoseRowAdapter.Row> slotRows = new ArrayList<>();
            boolean allTaken = true;
            for (ReminderPlan.Dose d : due) {
                if (!d.slot.equals(slot)) continue;
                Medication m = p.medications.get(d.medIndex);
                boolean taken = isTaken(records, today, d);
                if (!taken) allTaken = false;
                Long at = doseTimes.get(today + "|" + slot + "|" + d.medIndex);
                String timeText = taken && at != null
                        ? app.getString(R.string.dose_taken_at,
                        Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).format(hm))
                        : "";
                String label = m.dose.isEmpty() ? m.name : m.name + ", " + m.dose;
                slotRows.add(DoseRowAdapter.Row.dose(slot, d.medIndex, m.name, label, taken, timeText));
            }
            if (slotRows.isEmpty()) continue;
            String header = app.getString(R.string.slot_with_time, Notifications.slotLabel(app, slot),
                    times.get(slot).format(hm));
            s.rows.add(DoseRowAdapter.Row.header(slot, header, allTaken));
            s.rows.addAll(slotRows);
        }

        for (int i : ReminderPlan.asNeeded(p.medications)) {
            Medication m = p.medications.get(i);
            s.asNeeded.add(m.dose.isEmpty() ? m.name : m.name + ", " + m.dose);
        }

        RecoveryWindow w = WindowGuard.window(app);
        LocalDate from = today.minusDays(6);
        if (w != null && from.isBefore(w.dischargeDate)) from = w.dischargeDate;
        int expected = 0;
        int taken = 0;
        for (LocalDate d = from; !d.isAfter(today); d = d.plusDays(1)) {
            for (ReminderPlan.Dose dose : ReminderPlan.dosesFor(d, p.medications)) {
                expected++;
                if (isTaken(records, d, dose)) taken++;
            }
        }
        s.weekText = expected == 0 ? null : app.getString(R.string.care_week_adherence, taken, expected);

        ZonedDateTime now = ZonedDateTime.now();
        for (Appointment a : p.appointments) if (!a.start.isBefore(now)) s.visits.add(a);
        s.visits.sort((x, y) -> x.start.compareTo(y.start));
        s.guide = p.guide;
        return s;
    }
}
