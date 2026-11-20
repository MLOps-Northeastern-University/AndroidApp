package com.careloop.patient.ui.meds;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.format.DateFormat;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.fragment.NavHostFragment;

import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;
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
import com.careloop.patient.databinding.ItemDoseCompactBinding;
import com.careloop.patient.databinding.ItemMedicineBinding;
import com.careloop.patient.databinding.ItemWeekDayBinding;
import com.careloop.patient.meds.Medicines;
import com.careloop.patient.ui.Format;
import com.careloop.patient.ui.widget.DoseRingView;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Medicines: the day at a glance (the dose ring, the CareLoop mark drawn from the patient's own day, and how many
 * are taken), the next dose with big Taken and Skip, the rest of today as short rows to tap, the week's doses on
 * time (within an hour, as Careportal counts adherence), the medicines and their reminder times, and an extra dose.
 */
public class MedicinesFragment extends Fragment {
    private static final String PICKER_TAG = "reminder";
    private static final String STATE_MED = "reminder_medicine";
    private static final String STATE_SLOT = "reminder_slot";
    /** A dose counts as due (the one to take now) from this long before its time. */
    private static final Duration DUE_FROM = Duration.ofMinutes(30);

    private FragmentMedicinesBinding binding;
    private MedicinesViewModel vm;
    // The reminder the open time picker is for. Saved, so the picker still works after a rotation.
    private String pickerMedicineId;
    private LocalTime pickerSlot;
    private AlertDialog openDose;   // a dose opened from its short row; closed once anything changes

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
        if (openDose != null && openDose.isShowing()) openDose.dismiss();
        openDose = null;
        CarePlan plan = s.plan;
        binding.medsChanged.getRoot().setVisibility(s.changed ? View.VISIBLE : View.GONE);
        LocalStore.DoseEntry next = next(s.today);
        renderSummary(s, next);
        renderNext(plan, next);
        renderToday(plan, s, next);
        renderWeek(plan, s);
        renderMedicines(plan);
        binding.medsExtra.setVisibility(plan.prescription.medicines.isEmpty() ? View.GONE : View.VISIBLE);
        binding.medsExtra.setOnClickListener(v -> askExtra(plan));
    }

    /** The first dose of today not marked yet: the one to take next. */
    private static LocalStore.DoseEntry next(List<LocalStore.DoseEntry> today) {
        for (LocalStore.DoseEntry e : today) if (e.isPending()) return e;
        return null;
    }

    // ---- The day at a glance ----

    private void renderSummary(MedicinesViewModel.State s, LocalStore.DoseEntry next) {
        Instant now = Instant.now();
        int taken = 0;
        List<DoseRingView.Mark> marks = new ArrayList<>();
        for (LocalStore.DoseEntry e : s.today) {
            if (Dose.TAKEN.equals(e.status)) taken++;
            marks.add(new DoseRingView.Mark(e.dose.time, ringState(e, now)));
        }
        binding.medsRing.setDay(marks, LocalTime.now());
        if (s.today.isEmpty()) {
            binding.medsCount.setText(R.string.meds_none_today);
            binding.medsNextLine.setText(null);
        } else {
            binding.medsCount.setText(getString(R.string.meds_count, taken, s.today.size()));
            if (taken == s.today.size()) binding.medsNextLine.setText(R.string.meds_all_done);
            else if (next == null) binding.medsNextLine.setText(R.string.meds_nothing_more);
            else if (now.isAfter(next.dose.scheduledFor.plus(DUE_FROM))) {
                binding.medsNextLine.setText(getString(R.string.meds_not_marked, Format.time(next.dose.time)));
            } else if (!now.isBefore(next.dose.scheduledFor.minus(DUE_FROM))) {
                binding.medsNextLine.setText(getString(R.string.meds_due_now, Format.time(next.dose.time)));
            } else {
                binding.medsNextLine.setText(getString(R.string.meds_next_at, Format.time(next.dose.time), until(next.dose.scheduledFor)));
            }
        }
        binding.medsSummaryCard.setContentDescription(getString(R.string.meds_summary_desc,
                binding.medsCount.getText(), binding.medsNextLine.getText()));
    }

    private static int ringState(LocalStore.DoseEntry e, Instant now) {
        if (Dose.TAKEN.equals(e.status)) return DoseRingView.TAKEN;
        if (Dose.SKIPPED.equals(e.status)) return DoseRingView.SKIPPED;
        if (Dose.MISSED.equals(e.status)) return DoseRingView.MISSED;
        return now.isBefore(e.dose.scheduledFor.minus(DUE_FROM)) ? DoseRingView.LATER : DoseRingView.DUE;
    }

    /** "in 40 min", "in about 3 hours". */
    private String until(Instant at) {
        long min = Math.max(1, Duration.between(Instant.now(), at).toMinutes());
        if (min < 60) return getString(R.string.meds_in_minutes, min);
        int hours = (int) Math.round(min / 60.0);
        return getResources().getQuantityString(R.plurals.meds_in_hours, hours, hours);
    }

    // ---- The next dose, with big buttons ----

    private void renderNext(CarePlan plan, LocalStore.DoseEntry next) {
        binding.medsNextCard.setVisibility(next == null ? View.GONE : View.VISIBLE);
        binding.medsNextSlot.removeAllViews();
        if (next == null) return;
        Instant now = Instant.now();
        String time = Format.time(next.dose.time);
        if (now.isAfter(next.dose.scheduledFor.plus(DUE_FROM))) binding.medsNextLabel.setText(getString(R.string.meds_late_label, time));
        else if (!now.isBefore(next.dose.scheduledFor.minus(DUE_FROM))) binding.medsNextLabel.setText(getString(R.string.meds_now_label, time));
        else binding.medsNextLabel.setText(getString(R.string.meds_next_label, time, until(next.dose.scheduledFor)));
        ItemDoseBinding row = ItemDoseBinding.inflate(getLayoutInflater(), binding.medsNextSlot, true);
        DoseRows.bind(row, next, plan.prescription.medicine(next.dose.medicineId));
    }

    // ---- The rest of today, as short rows ----

    private void renderToday(CarePlan plan, MedicinesViewModel.State s, LocalStore.DoseEntry next) {
        binding.medsTodayList.removeAllViews();
        LayoutInflater inflater = getLayoutInflater();
        ZoneId zone = ZoneId.systemDefault();
        Instant now = Instant.now();
        if (s.today.isEmpty() && s.extrasToday.isEmpty()) {
            binding.medsTodayList.addView(note(R.string.meds_none_today));
            return;
        }
        for (LocalStore.DoseEntry e : s.today) {
            ItemDoseCompactBinding row = ItemDoseCompactBinding.inflate(inflater, binding.medsTodayList, true);
            Medicine m = plan.prescription.medicine(e.dose.medicineId);
            row.doseCTime.setText(Format.time(e.dose.time));
            row.doseCName.setText(m == null ? e.dose.medicineId : m.name);
            String label;
            int state = ringState(e, now);
            if (Dose.TAKEN.equals(e.status) && e.takenAt != null) {
                label = getString(R.string.dose_status_taken, Format.time(e.takenAt.atZone(zone).toLocalTime()));
            } else if (Dose.SKIPPED.equals(e.status)) {
                label = getString(R.string.dose_status_skipped);
            } else if (Dose.MISSED.equals(e.status)) {
                label = getString(R.string.meds_row_missed);
            } else if (now.isAfter(e.dose.scheduledFor.plus(DUE_FROM))) {
                label = getString(R.string.meds_row_not_marked);
            } else if (state == DoseRingView.DUE) {
                label = getString(R.string.meds_row_due);
            } else {
                label = getString(e == next ? R.string.meds_row_next : R.string.meds_row_later);
            }
            row.doseCLabel.setText(label);
            row.doseCMark.setImageDrawable(mark(state));
            row.getRoot().setContentDescription(Format.time(e.dose.time) + ", " + row.doseCName.getText() + ", " + label);
            row.getRoot().setOnClickListener(v -> openDose(plan, e));
        }
        for (Medicines.Extra x : s.extrasToday) {
            ItemDoseCompactBinding row = ItemDoseCompactBinding.inflate(inflater, binding.medsTodayList, true);
            Medicine m = plan.prescription.medicine(x.medicineId);
            row.doseCTime.setText(Format.time(x.takenAt.atZone(zone).toLocalTime()));
            row.doseCLabel.setText(R.string.meds_row_extra);
            row.doseCName.setText(m == null ? x.medicineId : m.name);
            row.doseCMark.setImageDrawable(tinted(R.drawable.ic_add, androidx.appcompat.R.attr.colorPrimary));
            row.getRoot().setClickable(false);
            row.getRoot().setContentDescription(row.doseCTime.getText() + ", " + row.doseCLabel.getText() + ", " + row.doseCName.getText());
        }
    }

    /** One dose, opened from its short row: the same Taken, Skip and Change as the next dose. */
    private void openDose(CarePlan plan, LocalStore.DoseEntry e) {
        ItemDoseBinding row = ItemDoseBinding.inflate(getLayoutInflater());
        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        row.getRoot().setPadding(pad, pad / 2, pad, 0);
        DoseRows.bind(row, e, plan.prescription.medicine(e.dose.medicineId));
        openDose = new MaterialAlertDialogBuilder(requireContext())
                .setView(row.getRoot())
                .setNegativeButton(R.string.meds_close, null)
                .show();
    }

    // ---- The week ----

    private void renderWeek(CarePlan plan, MedicinesViewModel.State s) {
        binding.medsWeek.removeAllViews();
        LayoutInflater inflater = getLayoutInflater();
        LocalDate today = LocalDate.now();
        int daysDue = 0, daysOnTime = 0;
        for (MedicinesViewModel.Day d : s.week) {
            ItemWeekDayBinding col = ItemWeekDayBinding.inflate(inflater, binding.medsWeek, true);
            String letter = d.date.getDayOfWeek().getDisplayName(TextStyle.NARROW, Locale.getDefault());
            col.weekLetter.setText(letter);
            if (d.date.equals(today)) {
                col.weekLetter.setTextColor(MaterialColors.getColor(col.getRoot(), androidx.appcompat.R.attr.colorPrimary));
                col.weekLetter.setTypeface(col.weekLetter.getTypeface(), android.graphics.Typeface.BOLD);
            }
            col.weekMark.setImageDrawable(weekMark(d));
            String day = Format.dayDate(d.date);
            col.getRoot().setContentDescription(d.due == 0 ? getString(R.string.meds_week_day_none, day)
                    : getString(R.string.meds_week_day, day, d.onTime, d.due));
            col.getRoot().setOnClickListener(v -> showDay(plan, d));
            if (d.due > 0) {
                daysDue++;
                if (d.allOnTime()) daysOnTime++;
            }
        }
        if (daysDue == 0) binding.medsWeekSummary.setText(R.string.meds_week_none);
        else binding.medsWeekSummary.setText(getResources().getQuantityString(R.plurals.meds_week_summary, daysDue, daysOnTime, daysDue));
    }

    /** One past day: each dose and what happened to it, and any extra doses. */
    private void showDay(CarePlan plan, MedicinesViewModel.Day d) {
        StringBuilder sb = new StringBuilder();
        ZoneId zone = ZoneId.systemDefault();
        for (LocalStore.DoseEntry e : d.doses) {
            Medicine m = plan.prescription.medicine(e.dose.medicineId);
            String status;
            if (Dose.TAKEN.equals(e.status) && e.takenAt != null) {
                status = getString(R.string.dose_status_taken, Format.time(e.takenAt.atZone(zone).toLocalTime()));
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
        for (Medicines.Extra x : d.extras) {
            Medicine m = plan.prescription.medicine(x.medicineId);
            if (sb.length() > 0) sb.append('\n');
            sb.append(getString(R.string.meds_day_line, Format.time(x.takenAt.atZone(zone).toLocalTime()),
                    m == null ? x.medicineId : m.name, getString(R.string.meds_row_extra)));
        }
        if (sb.length() == 0) sb.append(getString(R.string.meds_none_today));
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(Format.dayDate(d.date))
                .setMessage(sb)
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }

    // ---- The medicines, and their reminder times ----

    private void renderMedicines(CarePlan plan) {
        String by = Format.prescriber(plan);
        if (by == null) {
            binding.medsPrescribedBy.setText(plan.prescription.updatedAt == null ? getString(R.string.meds_prescribed_by_team)
                    : getString(R.string.meds_prescribed_by, getString(R.string.meds_your_team),
                            Format.shortDate(plan.prescription.updatedAt.atZone(ZoneId.systemDefault()).toLocalDate())));
        } else if (plan.prescription.updatedAt == null) {
            binding.medsPrescribedBy.setText(getString(R.string.meds_prescribed_by_no_date, by));
        } else {
            binding.medsPrescribedBy.setText(getString(R.string.meds_prescribed_by, by,
                    Format.shortDate(plan.prescription.updatedAt.atZone(ZoneId.systemDefault()).toLocalDate())));
        }
        binding.medsList.removeAllViews();
        Prefs prefs = Prefs.get(requireContext());
        LocalDate today = LocalDate.now();
        for (Medicine m : plan.prescription.medicines) {
            if (m.endDate != null && today.isAfter(m.endDate)) continue;
            ItemMedicineBinding card = ItemMedicineBinding.inflate(getLayoutInflater(), binding.medsList, true);
            card.medName.setText(m.name);
            card.medDose.setText(m.instructions == null ? m.dose : m.dose + ", " + m.instructions);
            List<String> times = new ArrayList<>();
            for (LocalTime t : m.times) {
                LocalTime r = prefs.reminderTime(m.medicineId, t);
                times.add(r.equals(t) ? Format.time(t) : getString(R.string.meds_reminder_moved, Format.time(t), Format.time(r)));
            }
            card.medTimes.setText(getString(R.string.meds_times_a_day, howOften(m.times.size()), String.join(", ", times)));
            card.medUntil.setVisibility(m.endDate == null ? View.GONE : View.VISIBLE);
            if (m.endDate != null) card.medUntil.setText(getString(R.string.meds_until, Format.shortDate(m.endDate)));
            card.medReminders.setOnClickListener(v -> pickSlot(m));
        }
    }

    private String howOften(int n) {
        if (n == 1) return getString(R.string.meds_once);
        if (n == 2) return getString(R.string.meds_twice);
        return getString(R.string.meds_n_times, n);
    }

    // ---- An extra dose ----

    private void askExtra(CarePlan plan) {
        List<Medicine> current = new ArrayList<>();
        LocalDate today = LocalDate.now();
        for (Medicine m : plan.prescription.medicines) if (m.endDate == null || !today.isAfter(m.endDate)) current.add(m);
        if (current.isEmpty()) return;
        if (current.size() == 1) {
            askExtraWhen(current.get(0));
            return;
        }
        String[] names = new String[current.size()];
        for (int i = 0; i < names.length; i++) names[i] = current.get(i).name + ", " + current.get(i).dose;
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.meds_extra_which)
                .setItems(names, (d, which) -> askExtraWhen(current.get(which)))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void askExtraWhen(Medicine m) {
        String[] choices = {getString(R.string.meds_extra_now), getString(R.string.meds_extra_other)};
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(getString(R.string.meds_extra_when))
                .setItems(choices, (d, which) -> {
                    if (which == 0) logExtra(m, Instant.now());
                    else pickExtraTime(m);
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void pickExtraTime(Medicine m) {
        LocalTime now = LocalTime.now();
        MaterialTimePicker picker = new MaterialTimePicker.Builder()
                .setTimeFormat(DateFormat.is24HourFormat(requireContext()) ? TimeFormat.CLOCK_24H : TimeFormat.CLOCK_12H)
                .setHour(now.getHour())
                .setMinute(now.getMinute())
                .setTitleText(getString(R.string.meds_extra_when))
                .build();
        picker.addOnPositiveButtonClickListener(v -> {
            LocalDateTime at = LocalDate.now().atTime(picker.getHour(), picker.getMinute());
            if (at.isAfter(LocalDateTime.now())) at = at.minusDays(1);   // a time later than now was yesterday's
            logExtra(m, at.atZone(ZoneId.systemDefault()).toInstant());
        });
        picker.show(getChildFragmentManager(), "extra_time");
    }

    private void logExtra(Medicine m, Instant at) {
        Context app = requireContext().getApplicationContext();
        String when = Format.time(at.atZone(ZoneId.systemDefault()).toLocalTime());
        CareLoopApp.io(() -> Medicines.logExtra(app, m.medicineId, at));
        if (binding != null) Snackbar.make(binding.getRoot(), getString(R.string.meds_extra_logged, when), Snackbar.LENGTH_LONG).show();
        DoseRows.askAboutMovement(requireActivity());   // an extra dose is often taken in an OFF: worth knowing
    }

    // ---- Marks: the same language as the ring ----

    private Drawable mark(int state) {
        Context ctx = requireContext();
        float dp = getResources().getDisplayMetrics().density;
        int primary = MaterialColors.getColor(ctx, androidx.appcompat.R.attr.colorPrimary, 0);
        switch (state) {
            case DoseRingView.TAKEN:
                return tinted(R.drawable.ic_check_circle, androidx.appcompat.R.attr.colorPrimary);
            case DoseRingView.MISSED:
                return circle(MaterialColors.getColor(ctx, com.google.android.material.R.attr.colorTertiary, 0), 0, 0);
            case DoseRingView.SKIPPED:
                return circle(MaterialColors.getColor(ctx, com.google.android.material.R.attr.colorOutline, 0), 0, 0);
            case DoseRingView.DUE:
                return circle(0, primary, Math.round(2.5f * dp));
            default:
                return circle(0, MaterialColors.getColor(ctx, com.google.android.material.R.attr.colorOutline, 0), Math.round(1.5f * dp));
        }
    }

    private Drawable weekMark(MedicinesViewModel.Day d) {
        Context ctx = requireContext();
        float dp = getResources().getDisplayMetrics().density;
        int primary = MaterialColors.getColor(ctx, androidx.appcompat.R.attr.colorPrimary, 0);
        int outline = MaterialColors.getColor(ctx, com.google.android.material.R.attr.colorOutline, 0);
        // No doses due (before monitoring, or later today): a small quiet dot, not an empty ring that looks missed.
        if (d.due == 0) return new android.graphics.drawable.InsetDrawable(circle(outline, 0, 0), Math.round(9 * dp));
        if (d.allOnTime()) return tinted(R.drawable.ic_check_circle, androidx.appcompat.R.attr.colorPrimary);
        if (d.taken > 0) {
            return circle(MaterialColors.getColor(ctx, com.google.android.material.R.attr.colorPrimaryContainer, 0),
                    primary, Math.round(2.5f * dp));
        }
        return circle(0, outline, Math.round(2f * dp));
    }

    private static GradientDrawable circle(int fill, int stroke, int strokePx) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(fill);
        if (strokePx > 0) g.setStroke(strokePx, stroke);
        return g;
    }

    private Drawable tinted(int res, int attr) {
        Drawable d = ContextCompat.getDrawable(requireContext(), res);
        if (d == null) return null;
        d = d.mutate();
        d.setTint(MaterialColors.getColor(requireContext(), attr, 0));
        return d;
    }

    private TextView note(int res) {
        TextView t = new TextView(requireContext());
        t.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyLarge);
        t.setText(res);
        int pad = (int) (getResources().getDimension(R.dimen.card_padding));
        t.setPadding(pad, pad / 2, pad, pad / 2);
        return t;
    }

    // ---- Reminder times ----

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
        if (openDose != null && openDose.isShowing()) openDose.dismiss();
        openDose = null;
        binding = null;
    }
}
