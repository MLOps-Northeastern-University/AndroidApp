package com.careloop.patient.ui.onboarding;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;

import com.careloop.patient.PermissionsRationaleActivity;
import com.careloop.patient.R;
import com.careloop.patient.databinding.FragmentConsentBinding;

/** What is shared, with whom, and until when. The names and dates follow on the confirm screen. */
public class ConsentFragment extends Fragment {
    private FragmentConsentBinding binding;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentConsentBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        binding.consentAgree.setOnClickListener(v ->
                NavHostFragment.findNavController(this).navigate(R.id.action_consent_to_enroll));
        binding.consentPolicy.setOnClickListener(v ->
                startActivity(new android.content.Intent(requireContext(), PermissionsRationaleActivity.class)));
        binding.consentNotNow.setOnClickListener(v -> NavHostFragment.findNavController(this).popBackStack());
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
