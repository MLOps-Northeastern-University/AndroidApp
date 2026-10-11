package com.careloop.patient.ui.today;

import android.app.Application;
import android.content.res.Resources;
import android.text.format.DateUtils;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MediatorLiveData;
import androidx.lifecycle.MutableLiveData;

import com.careloop.patient.Prefs;
import com.careloop.patient.R;
import com.careloop.patient.core.AdherenceRules;
import com.careloop.patient.core.AnomalyRules;
import com.careloop.patient.core.Baseline;
import com.careloop.patient.core.DataQuality;
import com.careloop.patient.core.ReminderPlan;
import com.careloop.patient.core.DailySummary;
import com.careloop.patient.core.Finding;
import com.careloop.patient.core.RecoveryWindow;
import com.careloop.patient.core.StepNudge;
import com.careloop.patient.data.Appointment;
import com.careloop.patient.data.CarePlan;
import com.careloop.patient.data.RecoveryRepository;
import com.careloop.patient.notify.Notifications;
import com.careloop.patient.privacy.WindowGuard;

import java.text.DecimalFormat;
import java.text.NumberFormat;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class TodayViewModel extends AndroidViewModel {

    public static final class VitalRow {
        public String value;
        public String unit;
        public String note;
        public boolean warn;
        public float[] spark;
    }

    public static final class TodayState {
        public String hello;
        public String syncedText;
        public int dayNumber;
        public int lengthDays;
        public String dayText;
        public String daysLeftText;
        public String windowOf;
        public String startDate;
        public String endDate;
        public String windowNote;
        public String ticksCd;
        public boolean checkInVisible;
        public int checkInBodyRes;
        public String stepsText;
        public String goalText;
        public int progress;
        public String nudge;
        public VitalRow rhr;
        public VitalRow rr;
        public VitalRow spo2;
        public VitalRow sleep;
        public boolean backgroundBlocked;
        public boolean noData;

        // v2
        public String reviewedText;            // null = hidden
        public String dataCheckCode;           // null = no problem
        public String dataCheckTitle;
        public String dataCheckBody;
        public String dataCheckFix;            // null = no button
        public String watchPackage;
        public boolean medsVisible;
        public String medsBody;
        public int medsTaken;
        public int medsDue;
        public boolean vitals2Visible;
        public boolean showWeight;
        public boolean showBp;
        public VitalRow weight;
        public VitalRow bp;
        public Appointment nextVisit;          // null = hidden
        public String nextVisitWhen;
    }

    /** Result of the last DataQualityProbe run, set by the fragment. */
    public static final class DataCheck {
        public final List<String> codes;
        public final String sourceName;
        public final Instant lastWatch;
        public final String watchPackage;
        public DataCheck(List<String> codes, String sourceName, Instant lastWatch, String watchPackage) {
            this.codes = codes;
            this.sourceName = sourceName;
            this.lastWatch = lastWatch;
            this.watchPackage = watchPackage;
        }
    }

    private static final int SPARK_DAYS = 7;

    private final LiveData<CarePlan> plan;
    private final LiveData<List<DailySummary>> summaries;
    private final MutableLiveData<Long> tick = new MutableLiveData<>(0L);
    private final LiveData<List<AdherenceRules.DoseRecord>> doses;
    private final LiveData<List<RecoveryRepository.ManualVital>> manual;
    private final MutableLiveData<DataCheck> dataCheck = new MutableLiveData<>();
    private final MediatorLiveData<TodayState> state = new MediatorLiveData<>();

    public TodayViewModel(@NonNull Application app) {
        super(app);
        RecoveryRepository repo = RecoveryRepository.get(app);
        plan = repo.observeCarePlan();
        summaries = repo.observeSummaries();
        LocalDate today = LocalDate.now();
        doses = repo.observeDoses(today, today);
        manual = repo.observeManualVitals(today.minusDays(7));
        state.addSource(doses, d -> recompute());
        state.addSource(manual, m -> recompute());
        state.addSource(dataCheck, d -> recompute());
        state.addSource(plan, p -> recompute());
        state.addSource(summaries, s -> recompute());
        state.addSource(tick, t -> recompute());
    }

    public LiveData<TodayState> state() { return state; }

    public void setDataCheck(DataCheck d) { dataCheck.setValue(d); }

    public void bump() {
        Long t = tick.getValue();
        tick.setValue(t == null ? 1L : t + 1L);
    }

    private void recompute() {
        CarePlan p = plan.getValue();
        Application app = getApplication();
        RecoveryWindow w = WindowGuard.window(app);
        if (p == null || w == null) return;
        Resources res = app.getResources();
        Prefs prefs = Prefs.get(app);
        LocalDate today = LocalDate.now();
        DateTimeFormatter f = DateTimeFormatter.ofPattern("MMM d", Locale.getDefault());
        NumberFormat nf = NumberFormat.getIntegerInstance();

        Map<LocalDate, DailySummary> byDate = new HashMap<>();
        List<DailySummary> list = summaries.getValue();
        if (list != null) for (DailySummary d : list) byDate.put(d.date, d);
        DailySummary t = byDate.get(today);

        TodayState s = new TodayState();
        s.hello = app.getString(R.string.today_hello, p.patientFirstName);
        long last = prefs.getLastSyncMs();
        if (last == 0L) {
            s.syncedText = app.getString(R.string.today_never_synced);
        } else {
            CharSequence rel = DateUtils.getRelativeTimeSpanString(last, System.currentTimeMillis(),
                    DateUtils.MINUTE_IN_MILLIS);
            s.syncedText = app.getString(R.string.today_synced, rel);
        }

        s.dayNumber = w.dayNumber(today);
        s.lengthDays = w.lengthDays;
        int daysLeft = w.daysLeft(today);
        s.dayText = app.getString(R.string.window_day, s.dayNumber);
        s.daysLeftText = res.getQuantityString(R.plurals.window_days_left, daysLeft, daysLeft);
        s.windowOf = app.getString(R.string.window_of, w.lengthDays);
        s.startDate = w.dischargeDate.format(f);
        s.endDate = w.endDate().format(f);
        s.windowNote = app.getString(R.string.window_note, p.careTeamName, s.endDate);
        s.ticksCd = app.getString(R.string.window_ticks_cd, s.dayNumber, w.lengthDays, s.endDate);

        s.checkInVisible = prefs.isCheckInPending() && today.equals(prefs.getLastCheckInPromptDate());
        String reason = prefs.getCheckInReason();
        if (Finding.RR_ABOVE_BASELINE.equals(reason)) {
            s.checkInBodyRes = R.string.checkin_card_body_breathing;
        } else if (Finding.SPO2_LOW_NIGHT.equals(reason)) {
            s.checkInBodyRes = R.string.checkin_card_body_oxygen;
        } else if (Finding.WEIGHT_GAIN.equals(reason)) {
            s.checkInBodyRes = R.string.checkin_card_body_weight;
        } else if (Finding.BP_VERY_HIGH.equals(reason) || Finding.BP_LOW.equals(reason)) {
            s.checkInBodyRes = R.string.checkin_card_body_bp;
        } else {
            s.checkInBodyRes = R.string.checkin_card_body_trend;
        }

        long steps = (t == null || t.steps == null) ? 0L : t.steps;
        int goal = Math.max(1, p.stepGoal);
        s.stepsText = nf.format(steps);
        s.goalText = app.getString(R.string.walk_goal, nf.format(p.stepGoal));
        s.progress = (int) Math.min(1000L, steps * 1000L / goal);
        int shortBy = StepNudge.stepsShort(steps, p.stepGoal);
        s.nudge = shortBy > 0
                ? app.getString(R.string.walk_short, nf.format(shortBy), p.doctorShortName, StepNudge.walkMinutes(shortBy))
                : app.getString(R.string.walk_met, p.doctorShortName);

        Baseline b = p.baseline;
        float[] rhrSpark = new float[SPARK_DAYS];
        float[] rrSpark = new float[SPARK_DAYS];
        float[] spoSpark = new float[SPARK_DAYS];
        float[] sleepSpark = new float[SPARK_DAYS];
        for (int i = 0; i < SPARK_DAYS; i++) {
            DailySummary d = byDate.get(today.minusDays(SPARK_DAYS - 1 - i));
            rhrSpark[i] = d == null || d.restingHr == null ? Float.NaN : d.restingHr;
            rrSpark[i] = d == null || d.respRateAvg == null ? Float.NaN : d.respRateAvg.floatValue();
            spoSpark[i] = d == null || d.spo2AvgPct == null ? Float.NaN : d.spo2AvgPct.floatValue();
            sleepSpark[i] = d == null || d.sleepMinutes == null ? Float.NaN : d.sleepMinutes;
        }

        // Resting heart rate
        s.rhr = new VitalRow();
        s.rhr.spark = rhrSpark;
        if (t == null || t.restingHr == null) {
            noData(app, s.rhr);
        } else {
            s.rhr.value = nf.format(t.restingHr);
            s.rhr.unit = app.getString(R.string.unit_bpm);
            DailySummary d3 = byDate.get(today.minusDays(3));
            if (d3 != null && d3.restingHr != null && t.restingHr - d3.restingHr >= 3) {
                s.rhr.note = app.getString(R.string.vital_up_over, t.restingHr - d3.restingHr);
                s.rhr.warn = true;
            } else {
                s.rhr.note = app.getString(R.string.vital_usual, nf.format(b.restingHr));
                s.rhr.warn = t.restingHr > b.restingHr + b.restingHrBand;
            }
        }

        // Breathing rate
        s.rr = new VitalRow();
        s.rr.spark = rrSpark;
        if (t == null || t.respRateAvg == null) {
            noData(app, s.rr);
        } else {
            s.rr.value = nf.format(Math.round(t.respRateAvg));
            s.rr.unit = app.getString(R.string.unit_breaths);
            s.rr.note = app.getString(R.string.vital_usual, nf.format(Math.round(b.respRate)));
            s.rr.warn = t.respRateAvg > b.respRate + b.respRateBand;
        }

        // Blood oxygen
        s.spo2 = new VitalRow();
        s.spo2.spark = spoSpark;
        if (t == null || t.spo2AvgPct == null) {
            noData(app, s.spo2);
        } else {
            s.spo2.value = nf.format(Math.round(t.spo2AvgPct));
            s.spo2.unit = app.getString(R.string.unit_percent);
            s.spo2.note = app.getString(R.string.vital_usual, nf.format(Math.round(b.spo2)));
            s.spo2.warn = t.spo2MinPct != null && t.spo2MinPct < 92.0;
        }

        // Sleep
        s.sleep = new VitalRow();
        s.sleep.spark = sleepSpark;
        if (t == null || t.sleepMinutes == null) {
            noData(app, s.sleep);
        } else {
            s.sleep.value = app.getString(R.string.sleep_duration, t.sleepMinutes / 60, t.sleepMinutes % 60);
            s.sleep.unit = "";
            if (t.wakeCount == null) {
                s.sleep.note = "";
            } else {
                s.sleep.note = res.getQuantityString(R.plurals.vital_woke, t.wakeCount, t.wakeCount);
                s.sleep.warn = t.wakeCount >= 6;
            }
        }

        s.backgroundBlocked = prefs.isBackgroundBlocked();
        s.noData = t == null || (t.steps == null && t.restingHr == null);

        computeV2(app, p, s, byDate, today);
        state.setValue(s);
    }

    private void computeV2(Application app, CarePlan p, TodayState s, Map<LocalDate, DailySummary> byDate,
                           LocalDate today) {
        Prefs prefs = Prefs.get(app);
        Locale loc = Locale.getDefault();
        DateTimeFormatter hm = DateTimeFormatter.ofPattern("h:mm a", loc);
        ZoneId zone = ZoneId.systemDefault();

        // Reviewed line
        String reviewed = prefs.getReviewedAt();
        if (reviewed != null) {
            try {
                ZonedDateTime at = ZonedDateTime.parse(reviewed).withZoneSameInstant(zone);
                if (at.toLocalDate().equals(today)) {
                    s.reviewedText = app.getString(R.string.today_reviewed_today, p.careTeamName, at.format(hm));
                } else if (at.toLocalDate().equals(today.minusDays(1))) {
                    s.reviewedText = app.getString(R.string.today_reviewed_yesterday, p.careTeamName, at.format(hm));
                }
            } catch (DateTimeParseException ignored) {
                // Unknown format: keep the line hidden.
            }
        }

        // Data check: first problem only
        DataCheck dc = dataCheck.getValue();
        if (dc != null && !dc.codes.isEmpty()) {
            String code = dc.codes.get(0);
            s.dataCheckCode = code;
            s.watchPackage = dc.watchPackage;
            if (DataQuality.HC_UNAVAILABLE.equals(code)) {
                s.dataCheckTitle = app.getString(R.string.dq_hc_title);
                s.dataCheckBody = app.getString(R.string.dq_hc_body);
            } else if (DataQuality.NO_STEPS_PERMISSION.equals(code)) {
                s.dataCheckTitle = app.getString(R.string.dq_perm_title);
                s.dataCheckBody = app.getString(R.string.dq_perm_body);
                s.dataCheckFix = app.getString(R.string.dq_fix_permissions);
            } else if (DataQuality.NO_RECENT_DATA.equals(code)) {
                s.dataCheckTitle = app.getString(R.string.dq_nodata_title);
                s.dataCheckBody = app.getString(R.string.dq_nodata_body);
                s.dataCheckFix = app.getString(R.string.dq_fix_hc);
            } else if (DataQuality.WATCH_SILENT.equals(code)) {
                s.dataCheckTitle = app.getString(R.string.dq_watch_title);
                if (dc.sourceName != null && dc.lastWatch != null) {
                    s.dataCheckBody = app.getString(R.string.dq_watch_body, dc.sourceName,
                            dc.lastWatch.atZone(zone).format(DateTimeFormatter.ofPattern("EEE h:mm a", loc)));
                } else {
                    s.dataCheckBody = app.getString(R.string.dq_watch_body_unknown);
                }
                if (dc.sourceName != null) s.dataCheckFix = app.getString(R.string.dq_fix_open_app, dc.sourceName);
            } else if (DataQuality.BATTERY_RESTRICTED.equals(code)) {
                s.dataCheckTitle = app.getString(R.string.dq_battery_title);
                s.dataCheckBody = app.getString(R.string.dq_battery_body);
                s.dataCheckFix = app.getString(R.string.dq_fix_battery);
            } else if (DataQuality.BACKGROUND_BLOCKED.equals(code)) {
                s.dataCheckTitle = app.getString(R.string.dq_bg_title);
                s.dataCheckBody = app.getString(R.string.dq_bg_body);
                s.dataCheckFix = app.getString(R.string.dq_fix_background);
            }
        }

        // Today's medicines
        List<ReminderPlan.Dose> due = ReminderPlan.dosesFor(today, p.medications);
        List<AdherenceRules.DoseRecord> records = doses.getValue() == null
                ? new ArrayList<AdherenceRules.DoseRecord>() : doses.getValue();
        s.medsVisible = !due.isEmpty();
        if (s.medsVisible) {
            Map<String, LocalTime> times = prefs.getSlotTimes();
            LocalDateTime now = LocalDateTime.now();
            String nextSlot = null;
            for (ReminderPlan.Dose d : due) {
                boolean taken = false;
                for (AdherenceRules.DoseRecord r : records) {
                    if (r.date.equals(today) && r.slot.equals(d.slot) && r.medIndex == d.medIndex
                            && r.status == AdherenceRules.TAKEN) {
                        taken = true;
                        break;
                    }
                }
                if (taken) {
                    s.medsTaken++;
                } else if (today.atTime(times.get(d.slot)).isAfter(now)
                        && (nextSlot == null || ReminderPlan.SLOTS.indexOf(d.slot) < ReminderPlan.SLOTS.indexOf(nextSlot))) {
                    nextSlot = d.slot;
                }
            }
            s.medsDue = due.size();
            if (s.medsTaken == s.medsDue) {
                s.medsBody = app.getString(R.string.meds_today_body_done, s.medsDue);
            } else if (nextSlot != null) {
                s.medsBody = app.getString(R.string.meds_today_body, s.medsTaken, s.medsDue,
                        Notifications.slotLabel(app, nextSlot), times.get(nextSlot).format(hm));
            } else {
                s.medsBody = app.getString(R.string.meds_today_body_late, s.medsTaken, s.medsDue);
            }
        }

        // Weight and blood pressure
        s.showWeight = p.monitorWeight;
        s.showBp = p.monitorBp;
        s.vitals2Visible = p.monitorWeight || p.monitorBp;
        List<Finding> todayFindings = AnomalyRules.evaluate(new ArrayList<>(byDate.values()), p.baseline, today);
        boolean weightWarn = false;
        boolean bpWarn = false;
        for (Finding f : todayFindings) {
            if (Finding.WEIGHT_GAIN.equals(f.code)) weightWarn = true;
            if (Finding.BP_VERY_HIGH.equals(f.code) || Finding.BP_LOW.equals(f.code)) bpWarn = true;
        }
        List<RecoveryRepository.ManualVital> manualList = manual.getValue() == null
                ? new ArrayList<RecoveryRepository.ManualVital>() : manual.getValue();
        boolean kg = Prefs.UNIT_KG.equals(prefs.getWeightUnit());
        String unit = app.getString(kg ? R.string.unit_kg : R.string.unit_lb);
        DecimalFormat one = new DecimalFormat("0.0");

        s.weight = new VitalRow();
        float[] wSpark = new float[SPARK_DAYS];
        float[] bpSpark = new float[SPARK_DAYS];
        for (int i = 0; i < SPARK_DAYS; i++) {
            DailySummary d = byDate.get(today.minusDays(SPARK_DAYS - 1 - i));
            wSpark[i] = d == null || d.weightKg == null ? Float.NaN : (float) toUnit(d.weightKg, kg);
            bpSpark[i] = d == null || d.bpSystolic == null ? Float.NaN : d.bpSystolic;
        }
        s.weight.spark = wSpark;
        DailySummary t = byDate.get(today);
        DailySummary y = byDate.get(today.minusDays(1));
        Double shownKg = t == null ? null : t.weightKg;
        if (shownKg == null) {
            long bestMs = Long.MIN_VALUE;
            for (RecoveryRepository.ManualVital m : manualList) {
                if (m.weightKg != null && m.createdAtMs > bestMs) {
                    bestMs = m.createdAtMs;
                    shownKg = m.weightKg;
                }
            }
            if (shownKg == null) {
                for (int i = 1; i <= 7 && shownKg == null; i++) {
                    DailySummary d = byDate.get(today.minusDays(i));
                    if (d != null && d.weightKg != null) shownKg = d.weightKg;
                }
            }
        }
        if (shownKg == null) {
            noData(app, s.weight);
        } else {
            s.weight.value = one.format(toUnit(shownKg, kg));
            s.weight.unit = unit;
            if (t != null && t.weightKg != null && y != null && y.weightKg != null) {
                double diff = toUnit(t.weightKg, kg) - toUnit(y.weightKg, kg);
                String sign = app.getString(diff >= 0 ? R.string.vital_weight_up : R.string.vital_weight_down);
                s.weight.note = app.getString(R.string.vital_weight_change, sign, one.format(Math.abs(diff)), unit);
                s.weight.warn = weightWarn;
            } else {
                s.weight.note = app.getString(R.string.vital_weight_none_yesterday);
                s.weight.warn = false;
            }
        }

        s.bp = new VitalRow();
        s.bp.spark = bpSpark;
        RecoveryRepository.ManualVital latestBp = null;
        for (RecoveryRepository.ManualVital m : manualList) {
            if (m.date.equals(today) && m.sys != null && m.dia != null
                    && (latestBp == null || m.createdAtMs > latestBp.createdAtMs)) {
                latestBp = m;
            }
        }
        if (latestBp != null) {
            s.bp.value = app.getString(R.string.bp_value, latestBp.sys, latestBp.dia);
            s.bp.unit = app.getString(R.string.unit_mmhg);
            s.bp.note = app.getString(R.string.vital_bp_measured,
                    Instant.ofEpochMilli(latestBp.createdAtMs).atZone(zone).format(hm));
            s.bp.warn = bpWarn;
        } else if (t != null && t.bpSystolic != null && t.bpDiastolic != null) {
            s.bp.value = app.getString(R.string.bp_value, t.bpSystolic, t.bpDiastolic);
            s.bp.unit = app.getString(R.string.unit_mmhg);
            s.bp.note = app.getString(R.string.vital_bp_daily_avg);
            s.bp.warn = bpWarn;
        } else {
            noData(app, s.bp);
        }

        // Next visit within 7 days
        ZonedDateTime nowZ = ZonedDateTime.now(zone);
        for (Appointment a : p.appointments) {
            if (!a.start.isBefore(nowZ) && a.start.isBefore(nowZ.plusDays(7))
                    && (s.nextVisit == null || a.start.isBefore(s.nextVisit.start))) {
                s.nextVisit = a;
            }
        }
        if (s.nextVisit != null) {
            s.nextVisitWhen = s.nextVisit.start.withZoneSameInstant(zone)
                    .format(DateTimeFormatter.ofPattern("EEE, MMM d, h:mm a", loc));
        }
    }

    private static double toUnit(double kg, boolean inKg) {
        return inKg ? kg : kg * 2.20462;
    }

    private static void noData(Application app, VitalRow row) {
        row.value = app.getString(R.string.vital_no_data);
        row.unit = "";
        row.note = "";
        row.warn = false;
    }
}
