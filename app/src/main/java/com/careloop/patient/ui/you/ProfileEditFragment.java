package com.careloop.patient.ui.you;

import android.content.Context;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;

import com.google.android.material.snackbar.Snackbar;
import com.careloop.patient.CareLoopApp;
import com.careloop.patient.R;
import com.careloop.patient.core.plan.CarePlan;
import com.careloop.patient.data.LocalStore;
import com.careloop.patient.databinding.FragmentProfileEditBinding;
import com.careloop.patient.profile.Profile;

/** Preferred name, phone, and email. Everything else in the profile comes from the care team. */
public class ProfileEditFragment extends Fragment {
    private FragmentProfileEditBinding binding;
    private boolean saving;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentProfileEditBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        binding.profileSave.setOnClickListener(v -> save());
        if (savedInstanceState != null) return;   // the fields keep what the patient typed
        Context app = requireContext().getApplicationContext();
        CareLoopApp.db(() -> {
            CarePlan p = LocalStore.get(app).carePlan();
            CareLoopApp.main(() -> {
                if (binding == null || p == null) return;
                binding.nameValue.setText(p.patient.preferredName == null ? p.patient.firstName : p.patient.preferredName);
                binding.phoneValue.setText(p.patient.phone);
                binding.emailValue.setText(p.patient.email);
            });
        });
    }

    private static String text(CharSequence s) { return s == null ? "" : s.toString(); }

    private void save() {
        if (saving || binding == null) return;
        String name = text(binding.nameValue.getText());
        String phone = text(binding.phoneValue.getText());
        String email = text(binding.emailValue.getText());
        if (!Profile.looksValid(phone, email)) {
            error(R.string.profile_invalid);
            return;
        }
        saving = true;
        binding.profileSave.setEnabled(false);
        binding.profileError.setVisibility(View.GONE);
        Context app = requireContext().getApplicationContext();
        CareLoopApp.net(() -> {
            int result = Profile.save(app, name, phone, email);
            CareLoopApp.main(() -> done(result));
        });
    }

    private void done(int result) {
        if (binding == null) return;
        saving = false;
        binding.profileSave.setEnabled(true);
        switch (result) {
            case Profile.SAVED:
            case Profile.NOTHING:
                CareLoopApp.notifyChanged();
                Snackbar.make(requireActivity().findViewById(android.R.id.content),
                        result == Profile.SAVED ? R.string.profile_saved : R.string.profile_nothing, Snackbar.LENGTH_SHORT).show();
                NavHostFragment.findNavController(this).popBackStack();
                break;
            case Profile.OFFLINE: error(R.string.profile_offline); break;
            case Profile.INVALID: error(R.string.profile_invalid); break;
            case Profile.ENDED: CareLoopApp.notifyEnded(requireContext()); break;
            default: error(R.string.profile_failed); break;
        }
    }

    private void error(int res) {
        binding.profileError.setText(res);
        binding.profileError.setVisibility(View.VISIBLE);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
