package com.careloop.patient.ui.onboarding;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.google.android.material.chip.Chip;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.careloop.patient.CareLoopApp;
import com.careloop.patient.Prefs;
import com.careloop.patient.R;
import com.careloop.patient.ui.Nav;
import com.careloop.patient.core.plan.CarePlan;
import com.careloop.patient.data.LocalStore;
import com.careloop.patient.databinding.FragmentConfirmTeamBinding;
import com.careloop.patient.privacy.Cleanup;
import com.careloop.patient.ui.Format;

/** Shows who the code belongs to before anything is read or shared. */
public class ConfirmTeamFragment extends Fragment {
    private FragmentConfirmTeamBinding binding;
    private CarePlan plan;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentConfirmTeamBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        binding.confirmYes.setEnabled(false);
        binding.confirmYes.setOnClickListener(v ->
                Nav.go(this, R.id.action_confirm_to_health_access));
        binding.confirmNo.setOnClickListener(v -> askForget());
        android.content.Context app = requireContext().getApplicationContext();
        CareLoopApp.db(() -> {
            CarePlan p = LocalStore.get(app).carePlan();
            CareLoopApp.main(() -> show(p));
        });
    }

    private void show(CarePlan p) {
        if (binding == null) return;
        plan = p;
        if (p == null) return;
        if (p.careTeam.isSet()) {
            // The clinic alone (no doctor yet): a heading instead of an empty line.
            binding.confirmDoctor.setText(p.careTeam.doctor.isEmpty() ? getString(R.string.care_team_row) : p.careTeam.doctor);
            binding.confirmHospital.setText(p.careTeam.hospital);
            binding.confirmPhone.setText(p.careTeam.clinicPhone);
        } else {
            // The Backend sends no care team yet: the patient confirms the window and the data instead.
            binding.confirmDoctor.setText(R.string.care_team_not_set);
            binding.confirmHospital.setText(null);
            binding.confirmPhone.setText(null);
        }
        binding.confirmWindow.setText(getString(R.string.confirm_window, Format.shortDate(p.monitoring.startDate),
                Format.shortDate(p.monitoring.endDate)));
        binding.confirmMetrics.removeAllViews();
        for (String m : p.metrics()) {
            Chip c = new Chip(requireContext());
            c.setText(Format.metric(requireContext(), m));
            c.setClickable(false);
            c.setCheckable(false);
            binding.confirmMetrics.addView(c);
        }
        binding.confirmWatch.setVisibility(p.wantsWatch() ? View.VISIBLE : View.GONE);
        if (p.wantsWatch()) {
            binding.confirmWatch.setText(getString(R.string.watch_confirm, Format.wrist(requireContext(), p.settings.watch.wrist),
                    Format.time(p.settings.watch.from), Format.time(p.settings.watch.to)));
        }
        binding.confirmYes.setEnabled(true);
    }

    private void askForget() {
        String phone = plan == null ? null : plan.careTeam.clinicPhone;
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.confirm_no_title)
                .setMessage(phone == null ? getString(R.string.confirm_no_body_unset) : getString(R.string.confirm_no_body, phone))
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.confirm_no_ok, (d, w) -> {
                    android.content.Context app = requireContext().getApplicationContext();
                    CareLoopApp.net(() -> {
                        Cleanup.run(app, Prefs.FORGOT_CODE);
                        CareLoopApp.main(() -> {
                            if (binding != null) Nav.go(this, R.id.action_global_welcome);
                        });
                    });
                })
                .show();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
