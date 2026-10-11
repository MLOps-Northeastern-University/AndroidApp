package com.careloop.patient.ui.onboarding;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.fragment.NavHostFragment;

import com.careloop.patient.BuildConfig;
import com.careloop.patient.R;
import com.careloop.patient.data.CarePlan;
import com.careloop.patient.databinding.FragmentEnrollBinding;

import java.time.format.DateTimeFormatter;
import java.util.Locale;

public class EnrollFragment extends Fragment {
    private FragmentEnrollBinding binding;
    private EnrollViewModel vm;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentEnrollBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        vm = new ViewModelProvider(this).get(EnrollViewModel.class);
        if (!"fake".equals(BuildConfig.API_MODE)) binding.enrollCodeLayout.setHelperText(null);

        binding.enrollSubmit.setOnClickListener(v -> submit());
        binding.enrollCode.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                submit();
                return true;
            }
            return false;
        });
        binding.enrollContinue.setOnClickListener(v ->
                NavHostFragment.findNavController(this).navigate(R.id.action_enroll_to_health_access));

        vm.state().observe(getViewLifecycleOwner(), s -> render());
        vm.plan().observe(getViewLifecycleOwner(), p -> render());
    }

    private void submit() {
        if (binding == null) return;
        binding.enrollCodeLayout.setError(null);
        CharSequence text = binding.enrollCode.getText();
        vm.enroll(text == null ? "" : text.toString());
    }

    private void render() {
        if (!isAdded() || binding == null) return;
        Integer s = vm.state().getValue();
        int state = s == null ? EnrollViewModel.IDLE : s;
        boolean loading = state == EnrollViewModel.LOADING;
        boolean success = state == EnrollViewModel.SUCCESS;

        binding.enrollProgress.setVisibility(loading ? View.VISIBLE : View.GONE);
        binding.enrollSubmit.setEnabled(!loading);
        binding.enrollCode.setEnabled(!loading);
        binding.enrollCodeLayout.setVisibility(success ? View.GONE : View.VISIBLE);
        binding.enrollSubmit.setVisibility(success ? View.GONE : View.VISIBLE);

        if (state == EnrollViewModel.ERROR) {
            Integer res = vm.errorRes().getValue();
            if (res != null) binding.enrollCodeLayout.setError(getString(res));
        }

        CarePlan plan = vm.plan().getValue();
        if (success && plan != null) {
            DateTimeFormatter f = DateTimeFormatter.ofPattern("MMM d", Locale.getDefault());
            binding.enrollConfirmTitle.setText(plan.careTeamName);
            binding.enrollConfirmBody.setText(getString(R.string.enroll_confirm_body, plan.hospitalName,
                    plan.dischargeDate.format(f), plan.dischargeDate.plusDays(plan.windowDays - 1L).format(f)));
            binding.enrollConfirmCard.setVisibility(View.VISIBLE);
            binding.enrollContinue.setVisibility(View.VISIBLE);
        } else {
            binding.enrollConfirmCard.setVisibility(View.GONE);
            binding.enrollContinue.setVisibility(View.GONE);
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
