package com.careloop.patient.ui.trends;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MediatorLiveData;
import androidx.lifecycle.MutableLiveData;

import com.careloop.patient.Prefs;
import com.careloop.patient.R;
import com.careloop.patient.core.AdherenceRules;
import com.careloop.patient.core.Baseline;
import com.careloop.patient.core.DailySummary;
import com.careloop.patient.core.RecoveryWindow;
import com.careloop.patient.core.ReminderPlan;
import com.careloop.patient.data.CarePlan;
import com.careloop.patient.data.RecoveryRepository;
import com.careloop.patient.privacy.WindowGuard;
import com.careloop.patient.ui.widget.BandLineChartView;
import com.careloop.patient.ui.widget.BarChartView;

import java.text.DecimalFormat;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class TrendsViewModel extends AndroidViewModel {
    public static final int RANGE_7 = 7;
    public static final int RANGE_14 = 14;
    public static final int RANGE_ALL = 0;

    public static final class TrendsState {
        public String subtitle;
        public BarChartView.Data steps;
        public BandLineChartView.Data rhr;
        public BandLineChartView.Data rr;
        public BarChartView.Data sleep;
        public String stepsCd;
        public String rhrCd;
        public String rrCd;
        public String sleepCd;

        // v2
        public boolean showWeight;
        public BandLineChartView.Data weight;
        public String weightCd;
        public boolean showBp;
        public float[] bpTop;
        public float[] bpBottom;
        public String[] bpLabels;
        public float bpMinY;
        public float bpMaxY;
        public float[] bpTicks;
        public String bpCd;
        public boolean showAdherence;
        public BarChartView.Data adherence;
        public String adherenceCd;
    }

    private final LiveData<CarePlan> plan;
    private final LiveData<List<DailySummary>> summaries;
    private final MutableLiveData<Integer> range = new MutableLiveData<>(RANGE_7);
    private final LiveData<List<AdherenceRules.DoseRecord>> doses;
    private final MediatorLiveData<TrendsState> state = new MediatorLiveData<>();

    public TrendsViewModel(@NonNull Application app) {
        super(app);
        RecoveryRepository repo = RecoveryRepository.get(app);
        plan = repo.observeCarePlan();
        summaries = repo.observeSummaries();
        RecoveryWindow w = WindowGuard.window(app);
        LocalDate today = LocalDate.now();
        doses = repo.observeDoses(w == null ? today.minusDays(120) : w.dischargeDate, today);
        state.addSource(doses, d -> recompute());
        state.addSource(plan, p -> recompute());
        state.addSource(summaries, s -> recompute());
        state.addSource(range, r -> recompute());
    }

    public LiveData<TrendsState> state() { return state; }

    public void setRange(int r) {
        Integer cur = range.getValue();
        if (cur == null || cur != r) range.setValue(r);
    }

    private void recompute() {
        CarePlan p = plan.getValue();
        Application app = getApplication();
        RecoveryWindow w = WindowGuard.window(app);
        if (p == null || w == null) return;
        Integer r = range.getValue();
        int mode = r == null ? RANGE_7 : r;

        LocalDate today = LocalDate.now();
        LocalDate from = mode == RANGE_ALL ? w.dischargeDate : today.minusDays(mode - 1L);
        if (from.isBefore(w.dischargeDate)) from = w.dischargeDate;
        if (from.isAfter(today)) from = today;
        int n = (int) ChronoUnit.DAYS.between(from, today) + 1;

        Map<LocalDate, DailySummary> byDate = new HashMap<>();
        List<DailySummary> list = summaries.getValue();
        if (list != null) for (DailySummary d : list) byDate.put(d.date, d);

        float[] steps = new float[n];
        float[] rhr = new float[n];
        float[] rr = new float[n];
        float[] sleep = new float[n];
        String[] labels = new String[n];
        for (int i = 0; i < n; i++) {
            LocalDate d = from.plusDays(i);
            DailySummary s = byDate.get(d);
            steps[i] = s == null || s.steps == null ? Float.NaN : s.steps;
            rhr[i] = s == null || s.restingHr == null ? Float.NaN : s.restingHr;
            rr[i] = s == null || s.respRateAvg == null ? Float.NaN : s.respRateAvg.floatValue();
            sleep[i] = s == null || s.sleepMinutes == null ? Float.NaN : s.sleepMinutes / 60f;
            if (mode == RANGE_7) {
                labels[i] = d.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.getDefault());
            } else {
                int dayNumber = w.dayNumber(d);
                labels[i] = (dayNumber % 7 == 1 || i == n - 1) ? "D" + dayNumber : "";
            }
        }

        DateTimeFormatter f = DateTimeFormatter.ofPattern("MMM d", Locale.getDefault());
        NumberFormat nf = NumberFormat.getIntegerInstance();
        Baseline b = p.baseline;
        TrendsState st = new TrendsState();
        st.subtitle = app.getString(R.string.trends_subtitle, from.format(f), today.format(f));

        // Steps
        BarChartView.Data sd = new BarChartView.Data();
        sd.values = steps;
        sd.labels = labels;
        sd.goal = p.stepGoal;
        sd.goalLabel = app.getString(R.string.walk_goal, nf.format(p.stepGoal));
        sd.todayIndex = n - 1;
        sd.maxY = Math.max(p.stepGoal * 1.2f, maxOf(steps, 0f) * 1.1f);
        sd.yTicks = new float[] {0f, round100(p.stepGoal / 3f), round100(2f * p.stepGoal / 3f), round100(p.stepGoal)};
        sd.fmt = TrendsViewModel::kFormat;
        st.steps = sd;

        st.rhr = band(rhr, labels, b.restingHr, b.restingHrBand, 5f, 10f);
        st.rr = band(rr, labels, (float) b.respRate, (float) b.respRateBand, 2f, 4f);

        // Sleep
        BarChartView.Data sl = new BarChartView.Data();
        sl.values = sleep;
        sl.labels = labels;
        sl.goal = Float.NaN;
        sl.todayIndex = -1;
        sl.maxY = 10f;
        sl.yTicks = new float[] {0f, 3f, 6f, 9f};
        sl.fmt = v -> Math.round(v) + "h";
        st.sleep = sl;

        String none = app.getString(R.string.cd_no_reading);
        st.stepsCd = app.getString(R.string.cd_chart_steps, n, fmt(steps[0], 0, none), fmt(steps[n - 1], 0, none));
        st.rhrCd = app.getString(R.string.cd_chart_rhr, n, fmt(rhr[0], 0, none), fmt(rhr[n - 1], 0, none));
        st.rrCd = app.getString(R.string.cd_chart_rr, n, fmt(rr[0], 1, none), fmt(rr[n - 1], 1, none));
        st.sleepCd = app.getString(R.string.cd_chart_sleep, n, fmt(sleep[0], 1, none), fmt(sleep[n - 1], 1, none));
        computeV2(app, p, st, byDate, from, n, labels);
        state.setValue(st);
    }

    private void computeV2(Application app, CarePlan p, TrendsState st, Map<LocalDate, DailySummary> byDate,
                           LocalDate from, int n, String[] labels) {
        boolean kg = Prefs.UNIT_KG.equals(Prefs.get(app).getWeightUnit());
        String unit = app.getString(kg ? R.string.unit_kg : R.string.unit_lb);
        String none = app.getString(R.string.cd_no_reading);
        float[] weight = new float[n];
        float[] sys = new float[n];
        float[] dia = new float[n];
        float[] adh = new float[n];
        List<AdherenceRules.DoseRecord> records = doses.getValue() == null
                ? new ArrayList<AdherenceRules.DoseRecord>() : doses.getValue();
        for (int i = 0; i < n; i++) {
            LocalDate d = from.plusDays(i);
            DailySummary s = byDate.get(d);
            weight[i] = s == null || s.weightKg == null ? Float.NaN : (float) (kg ? s.weightKg : s.weightKg * 2.20462);
            sys[i] = s == null || s.bpSystolic == null ? Float.NaN : s.bpSystolic;
            dia[i] = s == null || s.bpDiastolic == null ? Float.NaN : s.bpDiastolic;
            Double a = AdherenceRules.adherence(d, ReminderPlan.dosesFor(d, p.medications), records);
            adh[i] = a == null ? Float.NaN : (float) (a * 100.0);
        }

        st.showWeight = p.monitorWeight;
        if (st.showWeight) {
            float band = kg ? 0.9f : 2f;
            float base;
            if (p.baselineWeightKg != null) {
                base = (float) (kg ? p.baselineWeightKg : p.baselineWeightKg * 2.20462);
            } else {
                base = Float.NaN;
                for (float v : weight) if (!Float.isNaN(v)) { base = v; break; }
                band = 0f;
                if (Float.isNaN(base)) base = 0f;
            }
            st.weight = band(weight, labels, base, band, kg ? 1f : 2f, kg ? 2f : 4f);
            st.weightCd = app.getString(R.string.cd_chart_weight, n, weightText(weight[0], unit, none),
                    weightText(weight[n - 1], unit, none));
        }

        st.showBp = p.monitorBp;
        if (st.showBp) {
            st.bpTop = sys;
            st.bpBottom = dia;
            st.bpLabels = labels;
            float lo = minOf(dia, Float.NaN);
            float hi = maxOf(sys, Float.NaN);
            if (Float.isNaN(lo) || Float.isNaN(hi)) {
                st.bpMinY = 60f;
                st.bpMaxY = 160f;
            } else {
                st.bpMinY = (float) (Math.floor((lo - 10f) / 10f) * 10f);
                st.bpMaxY = (float) (Math.ceil((hi + 10f) / 10f) * 10f);
            }
            List<Float> ticks = new ArrayList<>();
            for (float t = (float) (Math.ceil(st.bpMinY / 20f) * 20f); t <= st.bpMaxY; t += 20f) ticks.add(t);
            st.bpTicks = new float[ticks.size()];
            for (int i = 0; i < ticks.size(); i++) st.bpTicks[i] = ticks.get(i);
            st.bpCd = app.getString(R.string.cd_chart_bp, n, fmt(sys[0], 0, none), fmt(sys[n - 1], 0, none));
        }

        st.showAdherence = ReminderPlan.asNeeded(p.medications).size() < p.medications.size();
        if (st.showAdherence) {
            BarChartView.Data ad = new BarChartView.Data();
            ad.values = adh;
            ad.labels = labels;
            ad.goal = 100f;
            ad.goalLabel = null;
            ad.todayIndex = n - 1;
            ad.maxY = 100f;
            ad.yTicks = new float[] {0f, 50f, 100f};
            ad.fmt = v -> Math.round(v) + "%";
            st.adherence = ad;
            st.adherenceCd = app.getString(R.string.cd_chart_adherence, n, fmt(adh[0], 0, none), fmt(adh[n - 1], 0, none));
        }
    }

    private static String weightText(float v, String unit, String none) {
        return Float.isNaN(v) ? none : String.format(Locale.getDefault(), "%.1f", v) + " " + unit;
    }

    private static BandLineChartView.Data band(float[] values, String[] labels, float base, float band,
                                               float roundStep, float tickStep) {
        BandLineChartView.Data d = new BandLineChartView.Data();
        d.values = values;
        d.labels = labels;
        d.base = base;
        d.band = band;
        float lo = Math.min(minOf(values, base - band), base - band);
        float hi = Math.max(maxOf(values, base + band), base + band);
        d.minY = (float) (Math.floor((lo - 3f) / roundStep) * roundStep);
        d.maxY = (float) (Math.ceil((hi + 3f) / roundStep) * roundStep);
        List<Float> ticks = new ArrayList<>();
        for (float t = (float) (Math.ceil(d.minY / tickStep) * tickStep); t <= d.maxY; t += tickStep) ticks.add(t);
        d.yTicks = new float[ticks.size()];
        for (int i = 0; i < ticks.size(); i++) d.yTicks[i] = ticks.get(i);
        return d;
    }

    private static float maxOf(float[] xs, float fallback) {
        float m = Float.NEGATIVE_INFINITY;
        for (float x : xs) if (!Float.isNaN(x)) m = Math.max(m, x);
        return m == Float.NEGATIVE_INFINITY ? fallback : m;
    }

    private static float minOf(float[] xs, float fallback) {
        float m = Float.POSITIVE_INFINITY;
        for (float x : xs) if (!Float.isNaN(x)) m = Math.min(m, x);
        return m == Float.POSITIVE_INFINITY ? fallback : m;
    }

    private static float round100(float v) { return Math.round(v / 100f) * 100f; }

    /** "1k" style: thousands with one decimal, trailing ".0" removed. */
    static String kFormat(float t) {
        if (t >= 1000f) return new DecimalFormat("0.#").format(Math.round(t / 100f) / 10.0) + "k";
        return String.valueOf(Math.round(t));
    }

    private static String fmt(float v, int decimals, String none) {
        if (Float.isNaN(v)) return none;
        if (decimals == 0) return NumberFormat.getIntegerInstance().format(Math.round(v));
        return String.format(Locale.getDefault(), "%.1f", v);
    }
}
