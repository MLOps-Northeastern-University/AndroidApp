package com.careloop.patient.ui.ended;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.careloop.patient.Prefs;
import com.careloop.patient.R;
import com.careloop.patient.databinding.FragmentEndedBinding;

/** "Monitoring has ended". There is no way back into the app from here. */
public class EndedFragment extends Fragment {
    private FragmentEndedBinding binding;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentEndedBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        boolean stopped = Prefs.ENDED_STOPPED.equals(Prefs.get(requireContext()).endedReason());
        binding.endedReason.setText(stopped ? R.string.ended_body_stopped : R.string.ended_body_window);
        binding.endedClose.setOnClickListener(v -> requireActivity().finishAndRemoveTask());
        requireActivity().getOnBackPressedDispatcher().addCallback(getViewLifecycleOwner(), new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() { requireActivity().finishAndRemoveTask(); }
        });
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
