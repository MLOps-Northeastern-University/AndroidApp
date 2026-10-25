package com.careloop.patient.ui.meds;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;

import com.google.android.material.color.MaterialColors;
import com.careloop.patient.CareLoopApp;
import com.careloop.patient.R;
import com.careloop.patient.core.dose.PrescriptionChange;
import com.careloop.patient.core.plan.CarePlan;
import com.careloop.patient.core.plan.Medicine;
import com.careloop.patient.data.LocalStore;
import com.careloop.patient.databinding.FragmentMedicinesChangedBinding;
import com.careloop.patient.databinding.ItemChangeBinding;
import com.careloop.patient.notify.Notifications;
import com.careloop.patient.Config;
import com.careloop.patient.ui.Format;
import com.careloop.patient.ui.Links;

import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/** "Your medicines changed": what is new, stopped, and different since the prescription the patient last saw. */
public class MedicinesChangedFragment extends Fragment {
    private FragmentMedicinesChangedBinding binding;
    private CarePlan plan;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentMedicinesChangedBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        Context app = requireContext().getApplicationContext();
        Notifications.cancel(app, Config.NOTIF_MEDICINES_CHANGED);
        binding.changedOk.setOnClickListener(v -> {
            CareLoopApp.db(() -> {
                LocalStore.get(app).markPrescriptionSeen();
                CareLoopApp.notifyChanged();
            });
            NavHostFragment.findNavController(this).popBackStack();
        });
        binding.changedCall.setOnClickListener(v -> {
            if (plan != null) Links.dial(this, plan.careTeam.dialNumber());
        });
        CareLoopApp.db(() -> {
            LocalStore store = LocalStore.get(app);
            CarePlan now = store.carePlan();
            CarePlan seen = store.seenPlan();
            PrescriptionChange change = now == null || seen == null ? null
                    : PrescriptionChange.between(seen.prescription, now.prescription);
            CareLoopApp.main(() -> render(now, change));
        });
    }

    private void render(CarePlan now, PrescriptionChange change) {
        if (binding == null || now == null) return;
        plan = now;
        String by = Format.prescriber(now);
        if (by == null) binding.changedBy.setText(R.string.meds_changed_by_team);
        else if (now.prescription.updatedAt == null) binding.changedBy.setText(getString(R.string.meds_changed_by_no_date, by));
        else binding.changedBy.setText(getString(R.string.meds_changed_by, by,
                Format.shortDate(now.prescription.updatedAt.atZone(ZoneId.systemDefault()).toLocalDate())));
        binding.changedList.removeAllViews();
        if (change == null) return;
        for (Medicine m : change.added) {
            add(R.string.change_new, com.google.android.material.R.attr.colorPrimaryContainer,
                    com.google.android.material.R.attr.colorOnPrimaryContainer, m.name,
                    getString(R.string.change_new_detail, m.dose, times(m.times)) + (m.instructions == null ? "" : "\n" + m.instructions));
        }
        for (PrescriptionChange.Changed c : change.changed) {
            List<String> lines = new ArrayList<>();
            if (c.nameChanged) lines.add(getString(R.string.change_name, c.after.name, c.before.name));
            if (c.doseChanged) lines.add(getString(R.string.change_dose, c.after.dose, c.before.dose));
            if (c.timesChanged) lines.add(getString(R.string.change_times, times(c.after.times), times(c.before.times)));
            if (c.instructionsChanged) {
                lines.add(getString(R.string.change_instructions, orNone(c.after.instructions), orNone(c.before.instructions)));
            }
            if (c.startDateChanged) {
                lines.add(getString(R.string.change_starts, starts(c.after), starts(c.before)));
            }
            if (c.endDateChanged) {
                lines.add(getString(R.string.change_until, until(c.after), until(c.before)));
            }
            if (lines.isEmpty()) continue;
            add(R.string.change_changed, com.google.android.material.R.attr.colorTertiaryContainer,
                    com.google.android.material.R.attr.colorOnTertiaryContainer, c.after.name, String.join("\n", lines));
        }
        for (Medicine m : change.removed) {
            add(R.string.change_stopped, com.google.android.material.R.attr.colorErrorContainer,
                    com.google.android.material.R.attr.colorOnErrorContainer, m.name, m.dose);
        }
    }

    private void add(int kind, int bgAttr, int fgAttr, String name, String detail) {
        ItemChangeBinding b = ItemChangeBinding.inflate(getLayoutInflater(), binding.changedList, true);
        b.changeKind.setText(kind);
        GradientDrawable pill = new GradientDrawable();
        pill.setCornerRadius(100f);
        pill.setColor(ColorStateList.valueOf(MaterialColors.getColor(b.getRoot(), bgAttr)));
        b.changeKind.setBackground(pill);
        b.changeKind.setTextColor(MaterialColors.getColor(b.getRoot(), fgAttr));
        b.changeName.setText(name);
        b.changeDetail.setText(detail);
    }

    private String orNone(String s) { return s == null ? getString(R.string.change_none) : s; }

    private String starts(Medicine m) {
        return m.startDate == null ? getString(R.string.change_starts_now) : Format.shortDate(m.startDate);
    }

    private String until(Medicine m) {
        return m.endDate == null ? getString(R.string.change_no_end) : Format.shortDate(m.endDate);
    }

    private static String times(List<LocalTime> ts) {
        List<String> out = new ArrayList<>();
        for (LocalTime t : ts) out.add(Format.time(t));
        return String.join(", ", out);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
