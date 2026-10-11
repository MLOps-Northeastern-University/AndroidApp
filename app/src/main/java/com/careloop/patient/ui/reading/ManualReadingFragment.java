package com.careloop.patient.ui.reading;

import android.content.Context;
import android.os.Bundle;
import android.text.format.DateFormat;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;

import com.google.android.material.chip.Chip;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.timepicker.MaterialTimePicker;
import com.google.android.material.timepicker.TimeFormat;
import com.careloop.patient.CareLoopApp;
import com.careloop.patient.Prefs;
import com.careloop.patient.R;
import com.careloop.patient.ui.Nav;
import com.careloop.patient.core.pack.SafetyRule;
import com.careloop.patient.notify.Notifications;
import com.careloop.patient.core.plan.CarePlan;
import com.careloop.patient.core.reading.ManualRanges;
import com.careloop.patient.core.reading.Metric;
import com.careloop.patient.core.reading.Reading;
import com.careloop.patient.core.reading.Units;
import com.careloop.patient.data.LocalStore;
import com.careloop.patient.databinding.FragmentManualReadingBinding;
import com.careloop.patient.readings.ManualReadings;
import com.careloop.patient.ui.Format;
import com.careloop.patient.ui.help.HelpFragment;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Type a blood sugar, blood pressure, or weight value when no device sends it. Converted to contract units here. */
public class ManualReadingFragment extends Fragment {
    private static final List<String> TYPES = Arrays.asList(Metric.BLOOD_GLUCOSE, Metric.BLOOD_PRESSURE, Metric.WEIGHT);

    private static final String STATE_METRIC = "metric";
    private static final String STATE_TIME = "time";

    private FragmentManualReadingBinding binding;
    private String metric;
    private LocalTime time;   // null = now

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentManualReadingBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        binding.weightUnit.check(Prefs.UNIT_KG.equals(Prefs.get(requireContext()).weightUnit()) ? R.id.unit_kg : R.id.unit_lb);
        binding.weightUnit.addOnButtonCheckedListener((g, id, checked) -> {
            if (checked) Prefs.get(requireContext()).setWeightUnit(id == R.id.unit_kg ? Prefs.UNIT_KG : Prefs.UNIT_LB);
        });
        binding.readingWhenChange.setOnClickListener(v -> pickTime());
        binding.readingSave.setOnClickListener(v -> save());
        if (savedInstanceState != null) {   // a rotation: keep the chosen type and time (the fields keep their text)
            metric = savedInstanceState.getString(STATE_METRIC);
            String t = savedInstanceState.getString(STATE_TIME);
            time = t == null ? null : LocalTime.parse(t);
        }
        Fragment open = getChildFragmentManager().findFragmentByTag("time");
        if (open instanceof MaterialTimePicker) listen((MaterialTimePicker) open);
        renderTime();
        Context app = requireContext().getApplicationContext();
        CareLoopApp.db(() -> {
            CarePlan plan = LocalStore.get(app).carePlan();
            CareLoopApp.main(() -> build(plan));
        });
    }

    private void build(CarePlan plan) {
        if (binding == null) return;
        List<String> types = new ArrayList<>();
        for (String t : TYPES) if (plan == null || plan.metrics().contains(t)) types.add(t);
        if (types.isEmpty()) types.addAll(TYPES);
        binding.readingType.removeAllViews();
        for (String t : types) {
            Chip c = new Chip(requireContext(), null, com.google.android.material.R.attr.chipStyle);
            c.setText(Format.metric(requireContext(), t));
            c.setCheckable(true);
            c.setTag(t);
            c.setMinHeight((int) (48 * getResources().getDisplayMetrics().density));
            c.setOnCheckedChangeListener((b, checked) -> {
                if (checked) show(t);
            });
            binding.readingType.addView(c);
        }
        int chosen = metric == null ? 0 : Math.max(0, types.indexOf(metric));
        ((Chip) binding.readingType.getChildAt(chosen)).setChecked(true);
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        out.putString(STATE_METRIC, metric);
        if (time != null) out.putString(STATE_TIME, time.toString());
    }

    private void show(String t) {
        metric = t;
        binding.glucoseGroup.setVisibility(Metric.BLOOD_GLUCOSE.equals(t) ? View.VISIBLE : View.GONE);
        binding.bpGroup.setVisibility(Metric.BLOOD_PRESSURE.equals(t) ? View.VISIBLE : View.GONE);
        binding.weightGroup.setVisibility(Metric.WEIGHT.equals(t) ? View.VISIBLE : View.GONE);
        binding.readingError.setVisibility(View.GONE);
    }

    private void pickTime() {
        LocalTime current = time == null ? LocalTime.now() : time;
        MaterialTimePicker p = new MaterialTimePicker.Builder()
                .setTimeFormat(DateFormat.is24HourFormat(requireContext()) ? TimeFormat.CLOCK_24H : TimeFormat.CLOCK_12H)
                .setHour(current.getHour())
                .setMinute(current.getMinute())
                .build();
        listen(p);
        p.show(getChildFragmentManager(), "time");
    }

    private void listen(MaterialTimePicker p) {
        p.addOnPositiveButtonClickListener(v -> {
            time = LocalTime.of(p.getHour(), p.getMinute());
            if (binding != null) renderTime();
        });
    }

    private void renderTime() {
        String when = time == null ? getString(R.string.just_now) : Format.time(time);
        binding.readingWhen.setText(getString(R.string.reading_when, when));
    }

    private Instant at() {
        return time == null ? Instant.now() : LocalDate.now().atTime(time).atZone(ZoneId.systemDefault()).toInstant();
    }

    private void error(String s) {
        binding.readingError.setText(s);
        binding.readingError.setVisibility(View.VISIBLE);
    }

    private static Double number(CharSequence s) {
        if (s == null) return null;
        try {
            return Double.parseDouble(s.toString().trim().replace(',', '.'));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private String range(double v, double min, double max, int decimals) {
        String fmt = "%." + decimals + "f";
        return getString(R.string.reading_error_range, getString(v < min ? R.string.reading_error_low : R.string.reading_error_high),
                String.format(Locale.getDefault(), fmt, min), String.format(Locale.getDefault(), fmt, max));
    }

    private void save() {
        if (binding == null || metric == null) return;
        binding.readingError.setVisibility(View.GONE);
        Instant at = at();
        if (at.isAfter(Instant.now().plusSeconds(60))) {
            error(getString(R.string.reading_error_future));
            return;
        }
        Reading r;
        switch (metric) {
            case Metric.BLOOD_GLUCOSE: {
                Double v = number(binding.glucoseValue.getText());
                if (v == null) { error(getString(R.string.reading_error_number)); return; }
                if (!ManualRanges.glucoseOk(v)) { error(range(v, ManualRanges.GLUCOSE_MIN, ManualRanges.GLUCOSE_MAX, 0)); return; }
                int meal = binding.glucoseMeal.getCheckedChipId();
                String m = meal == R.id.meal_before ? "before_meal" : meal == R.id.meal_after ? "after_meal"
                        : meal == R.id.meal_fasting ? "fasting" : null;
                r = ManualReadings.glucose(at, Math.round(v), m);
                break;
            }
            case Metric.BLOOD_PRESSURE: {
                Double s = number(binding.systolicValue.getText());
                Double d = number(binding.diastolicValue.getText());
                if (s == null || d == null) { error(getString(R.string.reading_error_number)); return; }
                if (!ManualRanges.systolicOk(s.intValue())) {
                    error(range(s, ManualRanges.SYSTOLIC_MIN, ManualRanges.SYSTOLIC_MAX, 0));
                    return;
                }
                if (!ManualRanges.diastolicOk(d.intValue())) {
                    error(range(d, ManualRanges.DIASTOLIC_MIN, ManualRanges.DIASTOLIC_MAX, 0));
                    return;
                }
                if (s <= d) { error(getString(R.string.reading_error_bp)); return; }
                r = ManualReadings.bloodPressure(at, s.intValue(), d.intValue());
                break;
            }
            default: {
                Double v = number(binding.weightValue.getText());
                if (v == null) { error(getString(R.string.reading_error_number)); return; }
                boolean lb = binding.weightUnit.getCheckedButtonId() != R.id.unit_kg;
                double kg = lb ? Units.lbToKg(v) : v;
                if (!ManualRanges.weightOk(kg)) {
                    double min = lb ? Units.kgToLb(ManualRanges.WEIGHT_MIN) : ManualRanges.WEIGHT_MIN;
                    double max = lb ? Units.kgToLb(ManualRanges.WEIGHT_MAX) : ManualRanges.WEIGHT_MAX;
                    error(range(v, min, max, 0));
                    return;
                }
                r = ManualReadings.weight(at, Units.round1(kg));
                break;
            }
        }
        binding.readingSave.setEnabled(false);
        Context app = requireContext().getApplicationContext();
        Reading reading = r;
        CareLoopApp.io(() -> {
            List<SafetyRule> hits = ManualReadings.save(app, reading);
            CareLoopApp.main(() -> done(app, hits));
            ManualReadings.scoreAndSend(app);
        });
    }

    private void done(Context app, List<SafetyRule> hits) {
        if (binding == null || isStateSaved()) {
            // The patient left the screen (Home, a rotation) before the answer came: Help cannot open here, so
            // a matched rule comes as the help notification instead of being lost.
            if (!hits.isEmpty()) Notifications.showHelp(app, hits.get(0));
            return;
        }
        CareLoopApp.notifyChanged();
        if (!hits.isEmpty()) {
            Nav.go(this, R.id.action_manual_reading_to_help, HelpFragment.args(hits.get(0).id));
            return;
        }
        Snackbar.make(requireActivity().findViewById(android.R.id.content), R.string.reading_saved, Snackbar.LENGTH_LONG).show();
        NavHostFragment.findNavController(this).popBackStack();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
