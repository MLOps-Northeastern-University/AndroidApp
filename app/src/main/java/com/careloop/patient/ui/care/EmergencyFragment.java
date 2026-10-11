package com.careloop.patient.ui.care;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.careloop.patient.R;
import com.careloop.patient.ui.Nav;
import com.careloop.patient.core.api.PatientRequest;
import com.careloop.patient.databinding.FragmentEmergencyBinding;
import com.careloop.patient.ui.Links;

/** "If this is an emergency, call 911 now". Shown before every urgent appointment request. */
public class EmergencyFragment extends Fragment {
    private FragmentEmergencyBinding binding;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentEmergencyBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        binding.emergencyCall.setOnClickListener(v -> Links.dial(this, "911"));
        binding.emergencyContinue.setOnClickListener(v -> Nav.go(this, R.id.action_emergency_to_form, RequestFormFragment.args(PatientRequest.URGENT_APPOINTMENT)));
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
