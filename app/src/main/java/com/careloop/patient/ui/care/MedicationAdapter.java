package com.careloop.patient.ui.care;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipDrawable;
import com.careloop.patient.R;
import com.careloop.patient.core.Medication;
import com.careloop.patient.databinding.ItemMedicationBinding;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Locale;

public class MedicationAdapter extends ListAdapter<Medication, MedicationAdapter.Holder> {

    private static final DiffUtil.ItemCallback<Medication> DIFF = new DiffUtil.ItemCallback<Medication>() {
        @Override
        public boolean areItemsTheSame(@NonNull Medication a, @NonNull Medication b) {
            return a.name.equals(b.name) && a.dose.equals(b.dose);
        }

        @Override
        public boolean areContentsTheSame(@NonNull Medication a, @NonNull Medication b) {
            return a.name.equals(b.name) && a.dose.equals(b.dose);
        }
    };

    public MedicationAdapter() {
        super(DIFF);
    }

    static final class Holder extends RecyclerView.ViewHolder {
        final ItemMedicationBinding b;
        Holder(ItemMedicationBinding b) {
            super(b.getRoot());
            this.b = b;
        }
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new Holder(ItemMedicationBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull Holder h, int position) {
        Medication m = getItem(position);
        h.b.medName.setText(m.name);
        h.b.medDose.setText(m.dose);
        h.b.medDose.setVisibility(m.dose.isEmpty() ? View.GONE : View.VISIBLE);

        h.b.medSchedule.removeAllViews();
        for (String s : m.schedule) {
            Chip chip = new Chip(h.b.getRoot().getContext());
            chip.setChipDrawable(ChipDrawable.createFromAttributes(chip.getContext(), null, 0,
                    com.google.android.material.R.style.Widget_Material3_Chip_Assist));
            chip.setText(s);
            chip.setClickable(false);
            chip.setCheckable(false);
            chip.setFocusable(false);
            h.b.medSchedule.addView(chip);
        }
        h.b.medSchedule.setVisibility(m.schedule.isEmpty() ? View.GONE : View.VISIBLE);

        String end = formatEnd(m.endDate);
        if (end == null) {
            h.b.medEnd.setVisibility(View.GONE);
        } else {
            h.b.medEnd.setText(h.b.getRoot().getContext().getString(R.string.meds_until, end));
            h.b.medEnd.setVisibility(View.VISIBLE);
        }
    }

    private static String formatEnd(String iso) {
        if (iso == null) return null;
        try {
            return LocalDate.parse(iso).format(DateTimeFormatter.ofPattern("MMM d", Locale.getDefault()));
        } catch (DateTimeParseException e) {
            return null;
        }
    }
}
