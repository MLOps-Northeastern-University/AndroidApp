package com.careloop.patient.ui.onboarding;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;

import com.careloop.patient.Prefs;
import com.careloop.patient.R;
import com.careloop.patient.databinding.FragmentWelcomeBinding;

public class WelcomeFragment extends Fragment {
    private FragmentWelcomeBinding binding;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentWelcomeBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        boolean signedOut = Prefs.ENDED_SIGNED_OUT.equals(Prefs.get(requireContext()).endedReason());
        binding.welcomeSignedOutCard.setVisibility(signedOut ? View.VISIBLE : View.GONE);
        binding.welcomeStart.setOnClickListener(v ->
                NavHostFragment.findNavController(this).navigate(R.id.action_welcome_to_consent));
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
