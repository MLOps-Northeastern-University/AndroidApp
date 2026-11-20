package com.careloop.patient.ui.messages;

import android.content.Context;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.FragmentActivity;
import androidx.navigation.Navigation;

import com.careloop.patient.CareLoopApp;
import com.careloop.patient.R;
import com.careloop.patient.core.api.PatientRequest;
import com.careloop.patient.core.plan.CarePlan;
import com.careloop.patient.data.LocalStore;
import com.careloop.patient.databinding.SheetGetHelpBinding;
import com.careloop.patient.ui.Links;
import com.careloop.patient.ui.care.RequestFormFragment;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;

/**
 * "Need help now?" from Messages. A message waits for clinic hours, so help here is a phone call: 911 first, then
 * the clinic, then a call back request (which the care team sees in the thread, like any request).
 */
public class GetHelpSheet extends BottomSheetDialogFragment {
    public static final String TAG = "get_help";

    private SheetGetHelpBinding binding;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = SheetGetHelpBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        binding.helpSheet911.setOnClickListener(v -> Links.dial(this, "911"));
        binding.helpSheetCallBack.setOnClickListener(v -> {
            FragmentActivity a = requireActivity();
            dismiss();
            Navigation.findNavController(a, R.id.nav_host)
                    .navigate(R.id.requestFormFragment, RequestFormFragment.args(PatientRequest.CALL_BACK));
        });
        Context app = requireContext().getApplicationContext();
        CareLoopApp.db(() -> {
            CarePlan plan = LocalStore.get(app).carePlan();
            CareLoopApp.main(() -> clinic(plan));
        });
    }

    /** The clinic's number from the care plan; without one (the Backend sends none yet), where to find it. */
    private void clinic(@Nullable CarePlan plan) {
        if (binding == null) return;
        String number = plan == null ? null : plan.careTeam.dialNumber();
        if (number == null) {
            binding.helpSheetClinic.setVisibility(View.GONE);
            binding.helpSheetClinicNote.setText(R.string.help_call_team_unset);
            return;
        }
        // The button stays short; the name, the number and the hours go under it, where they have room.
        binding.helpSheetClinic.setText(R.string.get_help_call_clinic);
        binding.helpSheetClinic.setOnClickListener(v -> Links.dial(this, number));
        StringBuilder note = new StringBuilder();
        if (plan.careTeam.hospital != null && !plan.careTeam.hospital.isEmpty()) note.append(plan.careTeam.hospital).append('\n');
        note.append(plan.careTeam.clinicPhone);
        note.append('\n').append(plan.careTeam.hours != null && !plan.careTeam.hours.isEmpty()
                ? getString(R.string.help_hours, plan.careTeam.hours) : getString(R.string.get_help_clinic_note));
        binding.helpSheetClinicNote.setText(note);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
