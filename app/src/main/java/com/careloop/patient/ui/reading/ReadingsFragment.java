package com.careloop.patient.ui.reading;

import android.content.Context;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;

import com.google.android.material.chip.Chip;
import com.google.android.material.color.MaterialColors;
import com.careloop.patient.CareLoopApp;
import com.careloop.patient.Config;
import com.careloop.patient.Prefs;
import com.careloop.patient.R;
import com.careloop.patient.core.plan.CarePlan;
import com.careloop.patient.core.reading.Metric;
import com.careloop.patient.core.reading.Reading;
import com.careloop.patient.core.reading.Units;
import com.careloop.patient.data.LocalStore;
import com.careloop.patient.databinding.FragmentReadingsBinding;
import com.careloop.patient.ui.Format;

import java.text.NumberFormat;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** The patient's own blood sugar, blood pressure, and weight readings from the last 8 days, newest first. */
public class ReadingsFragment extends Fragment {
    private static final List<String> KINDS = Arrays.asList(Metric.BLOOD_GLUCOSE, Metric.BLOOD_PRESSURE, Metric.WEIGHT);
    /** A sensor can send a blood sugar every 5 minutes; the list shows the newest ones only. */
    static final int MAX_ROWS = 300;

    private FragmentReadingsBinding binding;
    private final List<Reading> all = new ArrayList<>();
    private String shown;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentReadingsBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        binding.readingsAdd.setOnClickListener(v -> NavHostFragment.findNavController(this).navigate(R.id.manualReadingFragment));
        CareLoopApp.CHANGED.observe(getViewLifecycleOwner(), t -> load());
    }

    @Override
    public void onResume() {
        super.onResume();
        load();
    }

    private void load() {
        Context app = requireContext().getApplicationContext();
        CareLoopApp.db(() -> {
            LocalStore store = LocalStore.get(app);
            CarePlan plan = store.carePlan();
            List<Reading> r = store.readingsSince(Instant.now().minus(Duration.ofDays(Config.LOCAL_READING_DAYS)));
            CareLoopApp.main(() -> show(plan, r));
        });
    }

    private void show(CarePlan plan, List<Reading> readings) {
        if (binding == null || plan == null) return;
        all.clear();
        for (Reading r : readings) {
            // Another app's record can be incomplete; show only whole values.
            if (!KINDS.contains(r.metric) || r.value() == null) continue;
            if (Metric.BLOOD_PRESSURE.equals(r.metric) && r.diastolic() == null) continue;
            all.add(r);
        }
        all.sort((a, b) -> b.time.compareTo(a.time));
        if (binding.readingsFilter.getChildCount() == 0) {
            for (String k : KINDS) {
                if (!plan.metrics().contains(k)) continue;
                Chip c = new Chip(requireContext(), null, com.google.android.material.R.attr.chipStyle);
                c.setText(Format.metric(requireContext(), k));
                c.setCheckable(true);
                c.setMinHeight((int) (48 * getResources().getDisplayMetrics().density));
                c.setOnCheckedChangeListener((b, on) -> {
                    if (on) {
                        shown = k;
                        render();
                    }
                });
                binding.readingsFilter.addView(c);
                if (shown == null) shown = k;
                if (k.equals(shown)) c.setChecked(true);
            }
        }
        render();
    }

    private void render() {
        if (binding == null || shown == null) return;
        Context c = requireContext();
        binding.readingsList.removeAllViews();
        ZoneId zone = ZoneId.systemDefault();
        boolean lb = !Prefs.UNIT_KG.equals(Prefs.get(c).weightUnit());
        NumberFormat one = NumberFormat.getNumberInstance();
        one.setMaximumFractionDigits(1);
        LocalDate day = null;
        int count = 0;
        int total = 0;
        for (Reading r : all) if (shown.equals(r.metric)) total++;
        for (Reading r : all) {
            if (!shown.equals(r.metric)) continue;
            if (count == MAX_ROWS) {
                TextView more = new TextView(c);
                more.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyMedium);
                more.setText(getString(R.string.readings_more, MAX_ROWS, total));
                more.setPadding(0, dp(16), 0, 0);
                binding.readingsList.addView(more);
                break;
            }
            LocalDate d = r.time.atZone(zone).toLocalDate();
            if (!d.equals(day)) {
                day = d;
                TextView h = new TextView(c);
                h.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_TitleSmall);
                h.setText(Format.dayDate(d));
                h.setPadding(0, dp(16), 0, dp(4));
                h.setAccessibilityHeading(true);
                binding.readingsList.addView(h);
            }
            String value;
            if (Metric.BLOOD_GLUCOSE.equals(r.metric)) value = getString(R.string.readings_value_glucose, one.format(r.value()));
            else if (Metric.BLOOD_PRESSURE.equals(r.metric)) {
                value = getString(R.string.readings_value_bp, r.value().intValue(), r.diastolic().intValue());
            } else {
                value = lb ? getString(R.string.readings_value_lb, one.format(Units.kgToLb(r.value())))
                        : getString(R.string.readings_value_kg, one.format(r.value()));
            }
            StringBuilder detail = new StringBuilder(Format.time(r.time.atZone(zone).toLocalTime()));
            if (Reading.ENTRY_MANUAL.equals(r.entry())) detail.append(" · ").append(getString(R.string.latest_typed));
            String meal = r.meal();
            if ("after_meal".equals(meal)) detail.append(" · ").append(getString(R.string.reading_meal_after));
            else if ("before_meal".equals(meal)) detail.append(" · ").append(getString(R.string.reading_meal_before));
            else if ("fasting".equals(meal)) detail.append(" · ").append(getString(R.string.reading_meal_fasting));
            binding.readingsList.addView(row(c, value, detail.toString()));
            count++;
        }
        if (count == 0) {
            TextView t = new TextView(c);
            t.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyLarge);
            t.setText(R.string.readings_none);
            t.setPadding(0, dp(16), 0, 0);
            binding.readingsList.addView(t);
        }
    }

    private View row(Context c, String value, String detail) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setPadding(0, dp(6), 0, dp(6));
        l.setMinimumHeight(dp(48));
        TextView v = new TextView(c);
        v.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_TitleMedium);
        v.setText(value);
        TextView d = new TextView(c);
        d.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyMedium);
        d.setTextColor(MaterialColors.getColor(binding.getRoot(), com.google.android.material.R.attr.colorOnSurfaceVariant));
        d.setText(detail);
        d.setPadding(dp(12), 0, 0, 0);
        l.addView(v, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        l.addView(d, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        l.setContentDescription(value + ", " + detail);
        return l;
    }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
