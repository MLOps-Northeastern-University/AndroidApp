package com.careloop.patient.ui.trends;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.careloop.patient.R;
import com.careloop.patient.databinding.FragmentTrendsBinding;

public class TrendsFragment extends Fragment {
    private FragmentTrendsBinding binding;
    private TrendsViewModel vm;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentTrendsBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        vm = new ViewModelProvider(this).get(TrendsViewModel.class);
        binding.trendsRange.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (!isChecked) return;
            if (checkedId == R.id.trends_range_14) {
                vm.setRange(TrendsViewModel.RANGE_14);
            } else if (checkedId == R.id.trends_range_all) {
                vm.setRange(TrendsViewModel.RANGE_ALL);
            } else {
                vm.setRange(TrendsViewModel.RANGE_7);
            }
        });
        vm.state().observe(getViewLifecycleOwner(), this::render);
    }

    private void render(TrendsViewModel.TrendsState s) {
        if (!isAdded() || binding == null || s == null) return;
        binding.trendsSubtitle.setText(s.subtitle);
        binding.trendStepsChart.setData(s.steps);
        binding.trendStepsChart.setContentDescription(s.stepsCd);
        binding.trendRhrChart.setData(s.rhr);
        binding.trendRhrChart.setContentDescription(s.rhrCd);
        binding.trendRrChart.setData(s.rr);
        binding.trendRrChart.setContentDescription(s.rrCd);
        binding.trendSleepChart.setData(s.sleep);
        binding.trendSleepChart.setContentDescription(s.sleepCd);

        binding.trendWeightCard.setVisibility(s.showWeight ? View.VISIBLE : View.GONE);
        if (s.showWeight) {
            binding.trendWeightChart.setData(s.weight);
            binding.trendWeightChart.setContentDescription(s.weightCd);
        }
        binding.trendBpCard.setVisibility(s.showBp ? View.VISIBLE : View.GONE);
        if (s.showBp) {
            binding.trendBpChart.setData(s.bpTop, s.bpBottom, s.bpLabels, s.bpMinY, s.bpMaxY, s.bpTicks,
                    getString(R.string.trend_bp_top), getString(R.string.trend_bp_bottom));
            binding.trendBpChart.setContentDescription(s.bpCd);
        }
        binding.trendAdherenceCard.setVisibility(s.showAdherence ? View.VISIBLE : View.GONE);
        if (s.showAdherence) {
            binding.trendAdherenceChart.setData(s.adherence);
            binding.trendAdherenceChart.setContentDescription(s.adherenceCd);
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
