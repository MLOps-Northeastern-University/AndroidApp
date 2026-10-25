package com.careloop.patient.ui.meds;

import android.os.Bundle;
import android.text.format.DateFormat;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.fragment.NavHostFragment;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.timepicker.MaterialTimePicker;
import com.google.android.material.timepicker.TimeFormat;
import com.careloop.patient.CareLoopApp;
import com.careloop.patient.Prefs;
import com.careloop.patient.R;
import com.careloop.patient.core.dose.Dose;
import com.careloop.patient.core.plan.CarePlan;
import com.careloop.patient.core.plan.Medicine;
import com.careloop.patient.data.LocalStore;
import com.careloop.patient.databinding.FragmentMedicinesBinding;
import com.careloop.patient.databinding.ItemDoseBinding;
import com.careloop.patient.databinding.ItemHistoryDayBinding;
import com.careloop.patient.databinding.ItemMedicineBinding;
import com.careloop.patient.ui.Format;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/** The current prescription, today's doses with Taken and Skip, the last 7 days, and reminder times. */
public class MedicinesFragment extends Fragment {
    private static final String PICKER_TAG = "reminder";
    private static final String STATE_MED = "reminder_medicine";
    private static final String STATE_SLOT = "reminder_slot";

    private FragmentMedicinesBinding binding;
    private MedicinesViewModel vm;
    // The reminder the open time picker is for. Saved, so the picker still works after a rotation.
    private String pickerMedicineId;
    private LocalTime pickerSlot;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentMedicinesBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        vm = new ViewModelProvider(this).get(MedicinesViewModel.class);
        if (savedInstanceState != null && savedInstanceState.getString(STATE_SLOT) != null) {
            pickerMedicineId = savedInstanceState.getString(STATE_MED);
            pickerSlot = LocalTime.parse(savedInstanceState.getString(STATE_SLOT));
        }
        // A picker that was open survives a rotation, but its listeners do not: attach them again.
        Fragment open = getChildFragmentManager().findFragmentByTag(PICKER_TAG);
        if (open instanceof MaterialTimePicker && pickerSlot != null) listen((MaterialTimePicker) open);
        binding.medsChanged.medsChangedOpen.setOnClickListener(v ->
                NavHostFragment.findNavController(this).navigate(R.id.medicinesChangedFragment));
        vm.state().observe(getViewLifecycleOwner(), this::render);
        CareLoopApp.CHANGED.observe(getViewLifecycleOwner(), t -> vm.load());
    }

    @Override
    public void onResume() {
        super.onResume();
        vm.load();
    }

    private void render(MedicinesViewModel.State s) {
        if (binding == null || s == null) return;
        CarePlan plan = s.plan;
        LayoutInflater inflater = getLayoutInflater();
        binding.medsChanged.getRoot().setVisibility(s.changed ? View.VISIBLE : View.GONE);

        binding.medsTodayList.removeAllViews();
        if (s.today.isEmpty()) binding.medsTodayList.addView(note(R.string.meds_none_today));
        for (LocalStore.DoseEntry e : s.today) {
            ItemDoseBinding row = ItemDoseBinding.inflate(inflater, binding.medsTodayList, true);
            DoseRows.bind(row, e, plan.prescription.medicine(e.dose.medicineId));
        }

        String by = Format.prescriber(plan);
        if (by == null) binding.medsPrescribedBy.setText(R.string.meds_prescribed_by_team);
        else if (plan.prescription.updatedAt == null) binding.medsPrescribedBy.setText(getString(R.string.meds_prescribed_by_no_date, by));
        else binding.medsPrescribedBy.setText(getString(R.string.meds_prescribed_by, by,
                Format.shortDate(plan.prescription.updatedAt.atZone(ZoneId.systemDefault()).toLocalDate())));
        binding.medsList.removeAllViews();
        Prefs prefs = Prefs.get(requireContext());
        LocalDate today = LocalDate.now();
        for (Medicine m : plan.prescription.medicines) {
            if (m.endDate != null && today.isAfter(m.endDate)) continue;
            ItemMedicineBinding card = ItemMedicineBinding.inflate(inflater, binding.medsList, true);
            card.medName.setText(m.name);
            card.medDose.setText(m.instructions == null ? m.dose : m.dose + ", " + m.instructions);
            List<String> times = new ArrayList<>();
            for (LocalTime t : m.times) {
                LocalTime r = prefs.reminderTime(m.medicineId, t);
                times.add(r.equals(t) ? Format.time(t) : getString(R.string.meds_reminder_moved, Format.time(t), Format.time(r)));
            }
            card.medTimes.setText(getString(R.string.meds_reminders_at, String.join(", ", times)));
            card.medUntil.setVisibility(m.endDate == null ? View.GONE : View.VISIBLE);
            if (m.endDate != null) card.medUntil.setText(getString(R.string.meds_until, Format.shortDate(m.endDate)));
            card.medReminders.setOnClickListener(v -> pickSlot(m));
        }

        binding.medsHistoryList.removeAllViews();
        if (s.history.isEmpty()) binding.medsHistoryList.addView(note(R.string.meds_history_none));
        for (MedicinesViewModel.Day d : s.history) {
            ItemHistoryDayBinding row = ItemHistoryDayBinding.inflate(inflater, binding.medsHistoryList, true);
            row.historyDay.setText(Format.dayDate(d.date));
            row.historyCounts.setText(getString(R.string.meds_history_counts, d.taken, d.total));
            row.getRoot().setOnClickListener(v -> showDay(plan, d));
            row.getRoot().setContentDescription(Format.dayDate(d.date) + ", "
                    + getString(R.string.meds_history_counts, d.taken, d.total));
        }
    }

    /** One past day: each dose and what happened to it. */
    private void showDay(CarePlan plan, MedicinesViewModel.Day d) {
        StringBuilder sb = new StringBuilder();
        ZoneId zone = ZoneId.systemDefault();
        for (LocalStore.DoseEntry e : d.doses) {
            Medicine m = plan.prescription.medicine(e.dose.medicineId);
            String status;
            if (Dose.TAKEN.equals(e.status) && e.recordedAt != null) {
                status = getString(R.string.dose_status_taken, Format.time(e.recordedAt.atZone(zone).toLocalTime()));
            } else if (Dose.SKIPPED.equals(e.status)) {
                status = getString(R.string.dose_status_skipped);
            } else if (Dose.MISSED.equals(e.status)) {
                status = getString(R.string.meds_day_missed);
            } else {
                status = getString(R.string.meds_day_not_marked);
            }
            if (sb.length() > 0) sb.append('\n');
            sb.append(getString(R.string.meds_day_line, Format.time(e.dose.time), m == null ? e.dose.medicineId : m.name, status));
        }
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(Format.dayDate(d.date))
                .setMessage(sb)
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }

    private TextView note(int res) {
        TextView t = new TextView(requireContext());
        t.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyLarge);
        t.setText(res);
        int pad = (int) (12 * getResources().getDisplayMetrics().density);
        t.setPadding(0, pad, 0, pad);
        return t;
    }

    private void pickSlot(Medicine m) {
        if (m.times.size() == 1) {
            pickTime(m, m.times.get(0));
            return;
        }
        String[] labels = new String[m.times.size()];
        for (int i = 0; i < labels.length; i++) labels[i] = Format.time(m.times.get(i));
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.meds_pick_slot)
                .setItems(labels, (d, which) -> pickTime(m, m.times.get(which)))
                .show();
    }

    private void pickTime(Medicine m, LocalTime slot) {
        LocalTime current = Prefs.get(requireContext()).reminderTime(m.medicineId, slot);
        MaterialTimePicker picker = new MaterialTimePicker.Builder()
                .setTimeFormat(DateFormat.is24HourFormat(requireContext()) ? TimeFormat.CLOCK_24H : TimeFormat.CLOCK_12H)
                .setHour(current.getHour())
                .setMinute(current.getMinute())
                .setTitleText(getString(R.string.meds_reminder_hint))
                .setNegativeButtonText(R.string.meds_reset_reminder)
                .build();
        pickerMedicineId = m.medicineId;
        pickerSlot = slot;
        listen(picker);
        picker.show(getChildFragmentManager(), PICKER_TAG);
    }

    private void listen(MaterialTimePicker picker) {
        String medicineId = pickerMedicineId;
        LocalTime slot = pickerSlot;
        picker.addOnPositiveButtonClickListener(v -> save(medicineId, slot, LocalTime.of(picker.getHour(), picker.getMinute())));
        picker.addOnNegativeButtonClickListener(v -> save(medicineId, slot, slot));
    }

    private void save(String medicineId, LocalTime slot, LocalTime reminder) {
        if (!isAdded()) return;
        Prefs.get(requireContext()).setReminderTime(medicineId, slot, reminder);
        vm.reminderChanged();
        vm.load();
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        if (pickerSlot != null) {
            out.putString(STATE_MED, pickerMedicineId);
            out.putString(STATE_SLOT, pickerSlot.toString());
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
