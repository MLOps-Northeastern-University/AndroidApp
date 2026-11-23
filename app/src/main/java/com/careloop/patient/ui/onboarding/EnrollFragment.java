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

import com.careloop.patient.R;
import com.careloop.patient.ui.Nav;
import com.careloop.patient.databinding.FragmentEnrollBinding;
import com.careloop.patient.net.ApiProvider;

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
        if (!ApiProvider.isFake()) binding.enrollMessage.setVisibility(View.GONE);
        binding.enrollSubmit.setOnClickListener(v -> submit());
        binding.enrollCode.setOnComplete(code -> submit());   // the eighth letter sends it, like a one-time password
        binding.enrollCode.input().setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                submit();
                return true;
            }
            return false;
        });
        vm.state().observe(getViewLifecycleOwner(), s -> render(s == null ? EnrollViewModel.IDLE : s));
        if (savedInstanceState == null) binding.enrollCode.post(() -> {
            if (binding != null) binding.enrollCode.focus();
        });
    }

    private void submit() {
        if (binding == null) return;
        if (Integer.valueOf(EnrollViewModel.LOADING).equals(vm.state().getValue())) return;
        showMessage(null);
        vm.enroll(binding.enrollCode.code());
    }

    private void render(int state) {
        if (binding == null) return;
        boolean loading = state == EnrollViewModel.LOADING;
        binding.enrollProgress.setVisibility(loading ? View.VISIBLE : View.GONE);
        binding.enrollSubmit.setEnabled(!loading);
        binding.enrollCode.setEnabled(!loading);
        if (state == EnrollViewModel.ERROR) {
            Integer res = vm.errorRes().getValue();
            if (res != null) showMessage(getString(res));
        } else if (state == EnrollViewModel.SUCCESS) {
            Nav.go(this, R.id.action_enroll_to_confirm);
        }
    }

    /** A refused code: red boxes and the reason under them. Null: the demo hint again, or nothing. */
    private void showMessage(@Nullable String error) {
        binding.enrollCode.setError(error != null);
        if (error != null) {
            binding.enrollMessage.setVisibility(View.VISIBLE);
            binding.enrollMessage.setText(error);
            binding.enrollMessage.setTextColor(com.google.android.material.color.MaterialColors.getColor(binding.enrollMessage,
                    androidx.appcompat.R.attr.colorError));
        } else {
            binding.enrollMessage.setVisibility(ApiProvider.isFake() ? View.VISIBLE : View.GONE);
            binding.enrollMessage.setText(R.string.enroll_helper_demo);
            binding.enrollMessage.setTextColor(com.google.android.material.color.MaterialColors.getColor(binding.enrollMessage,
                    com.google.android.material.R.attr.colorOnSurfaceVariant));
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
