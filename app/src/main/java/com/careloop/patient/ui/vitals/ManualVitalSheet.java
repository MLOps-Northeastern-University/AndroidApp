package com.careloop.patient.ui.vitals;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;

import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.careloop.patient.CareLoopApp;
import com.careloop.patient.Prefs;
import com.careloop.patient.R;
import com.careloop.patient.crypto.VaultException;
import com.careloop.patient.data.CarePlan;
import com.careloop.patient.data.RecoveryRepository;
import com.careloop.patient.databinding.SheetManualVitalBinding;
import com.careloop.patient.sync.SyncCoordinator;

import java.time.LocalDate;

/** "Add a reading": weight and/or blood pressure, kept only in the app (encrypted), never written to Health Connect. */
public class ManualVitalSheet extends BottomSheetDialogFragment {
    private static final double LB_PER_KG = 2.20462;

    private SheetManualVitalBinding binding;
    private boolean saving;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = SheetManualVitalBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        Prefs prefs = Prefs.get(requireContext());
        boolean kg = Prefs.UNIT_KG.equals(prefs.getWeightUnit());
        binding.mvUnit.check(kg ? R.id.mv_unit_kg : R.id.mv_unit_lb);
        updateHint(kg);
        binding.mvUnit.addOnButtonCheckedListener((g, id, checked) -> {
            if (!checked) return;
            boolean toKg = id == R.id.mv_unit_kg;
            prefs.setWeightUnit(toKg ? Prefs.UNIT_KG : Prefs.UNIT_LB);
            updateHint(toKg);
        });
        binding.mvSave.setOnClickListener(v -> save());
        binding.mvCancel.setOnClickListener(v -> dismiss());

        Context app = requireContext().getApplicationContext();
        CareLoopApp.io(() -> {
            CarePlan plan = null;
            try {
                plan = RecoveryRepository.get(app).getCarePlanSync();
            } catch (VaultException ignored) {
                // Shredded: nothing to show; the sheet only offers Cancel.
            }
            boolean weight = plan == null || plan.monitorWeight;
            boolean bp = plan == null || plan.monitorBp;
            CareLoopApp.main(() -> {
                if (!isAdded() || binding == null) return;
                binding.mvUnit.setVisibility(weight ? View.VISIBLE : View.GONE);
                binding.mvWeightLayout.setVisibility(weight ? View.VISIBLE : View.GONE);
                binding.mvBpGroup.setVisibility(bp ? View.VISIBLE : View.GONE);
            });
        });
    }

    private void updateHint(boolean kg) {
        binding.mvWeightLayout.setHint(kg ? R.string.mv_weight_hint_kg : R.string.mv_weight_hint_lb);
    }

    private static String text(TextInputEditText e) {
        return e.getText() == null ? "" : e.getText().toString().trim();
    }

    private Double parseDouble(TextInputLayout layout, String s) {
        try {
            return Double.parseDouble(s.replace(',', '.'));
        } catch (NumberFormatException e) {
            layout.setError(getString(R.string.mv_error_range));
            return null;
        }
    }

    private Integer parseInt(TextInputLayout layout, String s) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            layout.setError(getString(R.string.mv_error_range));
            return null;
        }
    }

    private void save() {
        if (saving || binding == null) return;
        binding.mvWeightLayout.setError(null);
        binding.mvSysLayout.setError(null);
        binding.mvDiaLayout.setError(null);
        binding.mvPulseLayout.setError(null);
        binding.mvFormError.setVisibility(View.GONE);

        boolean weightShown = binding.mvWeightLayout.getVisibility() == View.VISIBLE;
        boolean bpShown = binding.mvBpGroup.getVisibility() == View.VISIBLE;
        String w = weightShown ? text(binding.mvWeight) : "";
        String sy = bpShown ? text(binding.mvSys) : "";
        String di = bpShown ? text(binding.mvDia) : "";
        String pu = bpShown ? text(binding.mvPulse) : "";
        boolean ok = true;

        if (w.isEmpty() && sy.isEmpty() && di.isEmpty()) {
            binding.mvFormError.setText(R.string.mv_error_empty);
            binding.mvFormError.setVisibility(View.VISIBLE);
            return;
        }

        Double kg = null;
        if (!w.isEmpty()) {
            Double value = parseDouble(binding.mvWeightLayout, w);
            if (value == null) {
                ok = false;
            } else {
                boolean inKg = binding.mvUnit.getCheckedButtonId() == R.id.mv_unit_kg;
                kg = inKg ? value : value / LB_PER_KG;
                if (kg < 30.0 || kg > 300.0) {
                    binding.mvWeightLayout.setError(getString(R.string.mv_error_range));
                    ok = false;
                }
            }
        }

        Integer sys = null;
        Integer dia = null;
        if (sy.isEmpty() != di.isEmpty()) {
            (sy.isEmpty() ? binding.mvSysLayout : binding.mvDiaLayout).setError(getString(R.string.mv_error_pair));
            ok = false;
        } else if (!sy.isEmpty()) {
            sys = parseInt(binding.mvSysLayout, sy);
            dia = parseInt(binding.mvDiaLayout, di);
            if (sys == null || dia == null) {
                ok = false;
            } else {
                if (sys < 60 || sys > 260) {
                    binding.mvSysLayout.setError(getString(R.string.mv_error_range));
                    ok = false;
                }
                if (dia < 30 || dia > 160) {
                    binding.mvDiaLayout.setError(getString(R.string.mv_error_range));
                    ok = false;
                } else if (dia >= sys) {
                    binding.mvDiaLayout.setError(getString(R.string.mv_error_order));
                    ok = false;
                }
            }
        }

        Integer pulse = null;
        if (!pu.isEmpty()) {
            pulse = parseInt(binding.mvPulseLayout, pu);
            if (pulse == null) {
                ok = false;
            } else if (pulse < 30 || pulse > 220) {
                binding.mvPulseLayout.setError(getString(R.string.mv_error_range));
                ok = false;
            }
        }
        if (!ok) return;

        saving = true;
        binding.mvSave.setEnabled(false);
        Context app = requireContext().getApplicationContext();
        final Double fKg = kg == null ? null : Math.round(kg * 10.0) / 10.0;
        final Integer fSys = sys;
        final Integer fDia = dia;
        final Integer fPulse = pulse;
        CareLoopApp.io(() -> {
            RecoveryRepository.get(app).insertManualVitalSync(LocalDate.now(), fKg, fSys, fDia, fPulse);
            SyncCoordinator.get().run(app, true);
            CareLoopApp.main(() -> afterSave(fSys, fDia));
        });
    }

    private void afterSave(Integer sys, Integer dia) {
        if (!isAdded()) return;
        FragmentActivity activity = requireActivity();
        Fragment parent = getParentFragment();
        if (sys != null && dia != null && (sys > 180 || dia > 120)) {
            new MaterialAlertDialogBuilder(activity)
                    .setTitle(R.string.bp_very_high_title)
                    .setMessage(R.string.bp_very_high_body)
                    .setPositiveButton(R.string.ci_call_911, (d, which) -> {
                        try {
                            activity.startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:911")));
                        } catch (ActivityNotFoundException ignored) {
                            // No dialer; the dialog text tells the patient to call.
                        }
                    })
                    .setNegativeButton(R.string.ok, null)
                    .show();
        } else if (sys != null && sys < 90) {
            new MaterialAlertDialogBuilder(activity)
                    .setTitle(R.string.bp_low_title)
                    .setMessage(R.string.bp_low_body)
                    .setPositiveButton(R.string.ok, null)
                    .show();
        } else if (parent != null && parent.getView() != null) {
            Snackbar.make(parent.getView(), R.string.mv_saved, Snackbar.LENGTH_SHORT).show();
        }
        dismiss();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
