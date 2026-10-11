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

import com.careloop.patient.R;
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
        if (!ApiProvider.isFake()) binding.enrollCodeLayout.setHelperText(null);
        binding.enrollSubmit.setOnClickListener(v -> submit());
        binding.enrollCode.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                submit();
                return true;
            }
            return false;
        });
        vm.state().observe(getViewLifecycleOwner(), s -> render(s == null ? EnrollViewModel.IDLE : s));
    }

    private void submit() {
        if (binding == null) return;
        binding.enrollCodeLayout.setError(null);
        CharSequence text = binding.enrollCode.getText();
        vm.enroll(text == null ? "" : text.toString());
    }

    private void render(int state) {
        if (binding == null) return;
        boolean loading = state == EnrollViewModel.LOADING;
        binding.enrollProgress.setVisibility(loading ? View.VISIBLE : View.GONE);
        binding.enrollSubmit.setEnabled(!loading);
        binding.enrollCode.setEnabled(!loading);
        if (state == EnrollViewModel.ERROR) {
            Integer res = vm.errorRes().getValue();
            if (res != null) binding.enrollCodeLayout.setError(getString(res));
        } else if (state == EnrollViewModel.SUCCESS) {
            NavHostFragment.findNavController(this).navigate(R.id.action_enroll_to_confirm);
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
