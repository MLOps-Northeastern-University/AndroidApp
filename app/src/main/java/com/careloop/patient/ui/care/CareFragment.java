package com.careloop.patient.ui.care;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.os.Bundle;
import android.provider.CalendarContract;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.BulletSpan;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationManagerCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.color.MaterialColors;
import com.google.android.material.snackbar.Snackbar;
import com.careloop.patient.Config;
import com.careloop.patient.CareLoopApp;
import com.careloop.patient.R;
import com.careloop.patient.core.AdherenceRules;
import com.careloop.patient.core.ReminderPlan;
import com.careloop.patient.data.Appointment;
import com.careloop.patient.data.CarePlan;
import com.careloop.patient.data.GuideSection;
import com.careloop.patient.data.RecoveryRepository;
import com.careloop.patient.databinding.FragmentCareBinding;
import com.careloop.patient.databinding.ItemAppointmentBinding;
import com.careloop.patient.databinding.ItemGuideSectionBinding;
import com.careloop.patient.sync.WorkScheduler;
import com.careloop.patient.widget.WidgetUpdater;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class CareFragment extends Fragment {
    private FragmentCareBinding binding;
    private CareViewModel vm;
    private final MedicationAdapter medsAdapter = new MedicationAdapter();
    private final AppointmentAdapter visitsAdapter = new AppointmentAdapter();
    private DoseRowAdapter doseAdapter;
    private String phone;

    /** "Add to calendar" with the visit details filled in. No calendar permission is needed. */
    public static void addToCalendar(Fragment f, Appointment a) {
        long startMs = a.start.toInstant().toEpochMilli();
        Intent i = new Intent(Intent.ACTION_INSERT).setData(CalendarContract.Events.CONTENT_URI)
                .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMs)
                .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, startMs + 60 * 60 * 1000L)
                .putExtra(CalendarContract.Events.TITLE, a.title)
                .putExtra(CalendarContract.Events.EVENT_LOCATION, a.location)
                .putExtra(CalendarContract.Events.DESCRIPTION, a.notes);
        try {
            f.startActivity(i);
        } catch (ActivityNotFoundException e) {
            if (f.getView() != null) Snackbar.make(f.getView(), R.string.no_calendar_app, Snackbar.LENGTH_LONG).show();
        }
    }

    static String formatWhen(Appointment a) {
        return a.start.withZoneSameInstant(ZoneId.systemDefault())
                .format(DateTimeFormatter.ofPattern("EEE, MMM d, h:mm a", Locale.getDefault()));
    }

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentCareBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        vm = new ViewModelProvider(this).get(CareViewModel.class);
        doseAdapter = new DoseRowAdapter(new DoseRowAdapter.Listener() {
            @Override public void onToggle(String slot, int medIndex, String medName, boolean taken) {
                setDoses(slot, medIndex, medName, taken);
            }
            @Override public void onMarkAll(String slot) {
                setDoses(slot, -1, null, true);
            }
        });
        binding.careTodayList.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.careTodayList.setAdapter(doseAdapter);
        binding.medsList.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.medsList.setAdapter(medsAdapter);
        binding.careVisitsList.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.careVisitsList.setAdapter(visitsAdapter);

        binding.careSections.addOnButtonCheckedListener((g, id, checked) -> {
            if (checked) showSection(id);
        });
        showSection(binding.careSections.getCheckedButtonId());
        binding.careTimes.setOnClickListener(v -> ReminderTimesDialog.show(this, () -> vm.bump()));
        binding.nurseCall.setOnClickListener(v -> dialNurse());

        vm.state().observe(getViewLifecycleOwner(), this::render);
        vm.medsList().observe(getViewLifecycleOwner(), m -> {
            if (!isAdded() || binding == null || m == null) return;
            binding.medsSource.setText(m.sourceRes);
            medsAdapter.submitList(m.meds);
            binding.medsEmpty.setVisibility(m.meds.isEmpty() ? View.VISIBLE : View.GONE);
        });
    }

    @Override
    public void onResume() {
        super.onResume();
        vm.bump();
    }

    private void showSection(int id) {
        if (binding == null) return;
        binding.careMeds.setVisibility(id == R.id.care_tab_visits || id == R.id.care_tab_guide ? View.GONE : View.VISIBLE);
        binding.careVisits.setVisibility(id == R.id.care_tab_visits ? View.VISIBLE : View.GONE);
        binding.careGuide.setVisibility(id == R.id.care_tab_guide ? View.VISIBLE : View.GONE);
    }

    /** medIndex -1 marks every due medicine in the slot as taken. Only today's doses are editable. */
    private void setDoses(String slot, int medIndex, String medName, boolean taken) {
        Context app = requireContext().getApplicationContext();
        CareLoopApp.io(() -> {
            RecoveryRepository repo = RecoveryRepository.get(app);
            LocalDate today = LocalDate.now();
            CarePlan plan = repo.getCarePlanSync();
            if (plan == null) return;
            List<ReminderPlan.Dose> due = ReminderPlan.dosesFor(today, plan.medications);
            if (medIndex >= 0) {
                repo.setDoseStatusSync(today, slot, medIndex, medName,
                        taken ? AdherenceRules.TAKEN : AdherenceRules.UNMARKED);
            } else {
                for (ReminderPlan.Dose d : due) {
                    if (d.slot.equals(slot)) {
                        repo.setDoseStatusSync(today, slot, d.medIndex, plan.medications.get(d.medIndex).name,
                                AdherenceRules.TAKEN);
                    }
                }
            }
            WidgetUpdater.updateAll(app);
            WorkScheduler.enqueueUpload(app);
            List<AdherenceRules.DoseRecord> records = repo.getDoseRecordsSync(today, today);
            boolean slotDone = true;
            for (ReminderPlan.Dose d : due) {
                if (d.slot.equals(slot) && !CareViewModel.isTaken(records, today, d)) slotDone = false;
            }
            if (slotDone) {
                NotificationManagerCompat.from(app).cancel(Config.NOTIF_MEDS_BASE + ReminderPlan.SLOTS.indexOf(slot));
            }
        });
    }

    private void render(CareViewModel.CareState s) {
        if (!isAdded() || binding == null || s == null) return;
        binding.careTodayTitle.setText(s.todayTitle);
        doseAdapter.submitList(s.rows);

        binding.careAsNeededList.removeAllViews();
        for (String text : s.asNeeded) {
            TextView tv = new TextView(requireContext());
            tv.setTextAppearance(resolveAttrStyle(com.google.android.material.R.attr.textAppearanceBodyLarge));
            tv.setMinHeight(dp(40));
            tv.setText(text);
            binding.careAsNeededList.addView(tv);
        }
        int asNeededVis = s.asNeeded.isEmpty() ? View.GONE : View.VISIBLE;
        binding.careAsNeededTitle.setVisibility(asNeededVis);
        binding.careAsNeededList.setVisibility(asNeededVis);

        binding.careWeek.setVisibility(s.weekText == null ? View.GONE : View.VISIBLE);
        binding.careWeek.setText(s.weekText);

        visitsAdapter.submit(s.visits);
        binding.careNoVisits.setVisibility(s.visits.isEmpty() ? View.VISIBLE : View.GONE);

        renderGuide(s);

        phone = s.nurseLinePhone;
        if (s.nurseLinePhone != null) {
            binding.nurseLine.setText(getString(R.string.nurse_line, s.nurseLinePhone, s.nurseLineHours));
            binding.nurseCard.setVisibility(View.VISIBLE);
        } else {
            binding.nurseCard.setVisibility(View.GONE);
        }
    }

    private void renderGuide(CareViewModel.CareState s) {
        binding.guideFrom.setText(getString(R.string.guide_from_team, s.careTeamName));
        binding.guideSections.removeAllViews();
        LayoutInflater inf = getLayoutInflater();
        int gap = dp(12);
        int errorContainer = MaterialColors.getColor(binding.getRoot(), com.google.android.material.R.attr.colorErrorContainer);
        int onErrorContainer = MaterialColors.getColor(binding.getRoot(), com.google.android.material.R.attr.colorOnErrorContainer);
        for (GuideSection g : s.guide) {
            ItemGuideSectionBinding gb = ItemGuideSectionBinding.inflate(inf, binding.guideSections, false);
            gb.guideTitle.setText(g.title);
            if (g.isUrgent()) {
                // Widget.CareLoop.Card.Danger: filled with colorErrorContainer, no outline.
                gb.getRoot().setCardBackgroundColor(ColorStateList.valueOf(errorContainer));
                gb.getRoot().setStrokeWidth(0);
                gb.guideTitle.setTextColor(onErrorContainer);
            }
            for (String item : g.items) {
                TextView tv = new TextView(requireContext());
                tv.setTextAppearance(resolveAttrStyle(com.google.android.material.R.attr.textAppearanceBodyLarge));
                SpannableString span = new SpannableString(item);
                span.setSpan(new BulletSpan(gap), 0, item.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                tv.setText(span);
                tv.setPadding(0, dp(6), 0, 0);
                if (g.isUrgent()) tv.setTextColor(onErrorContainer);
                gb.guideItems.addView(tv);
            }
            binding.guideSections.addView(gb.getRoot());
        }
        boolean empty = s.guide.isEmpty();
        binding.careNoGuide.setVisibility(empty ? View.VISIBLE : View.GONE);
        binding.guideFrom.setVisibility(empty ? View.GONE : View.VISIBLE);
        binding.guideConflictNote.setVisibility(empty ? View.GONE : View.VISIBLE);
    }

    private int resolveAttrStyle(int attr) {
        TypedValue tv = new TypedValue();
        requireContext().getTheme().resolveAttribute(attr, tv, true);
        return tv.resourceId;
    }

    private int dp(int v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    private void dialNurse() {
        if (phone == null) return;
        try {
            startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + phone.replaceAll("[^0-9]", ""))));
        } catch (ActivityNotFoundException ignored) {
            // No dialer; the number is shown on screen.
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding.careTodayList.setAdapter(null);
        binding.medsList.setAdapter(null);
        binding.careVisitsList.setAdapter(null);
        binding = null;
    }

    /** Upcoming visits as cards. */
    private final class AppointmentAdapter extends RecyclerView.Adapter<AppointmentAdapter.Holder> {
        private final List<Appointment> items = new ArrayList<>();

        final class Holder extends RecyclerView.ViewHolder {
            final ItemAppointmentBinding b;
            Holder(ItemAppointmentBinding b) { super(b.getRoot()); this.b = b; }
        }

        void submit(List<Appointment> list) {
            items.clear();
            items.addAll(list);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(ItemAppointmentBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int position) {
            Appointment a = items.get(position);
            h.b.apptTitle.setText(a.title);
            h.b.apptWhen.setText(formatWhen(a));
            h.b.apptWith.setText(a.clinician);
            h.b.apptWith.setVisibility(a.clinician.isEmpty() ? View.GONE : View.VISIBLE);
            h.b.apptWhere.setText(a.location);
            h.b.apptWhere.setVisibility(a.location.isEmpty() ? View.GONE : View.VISIBLE);
            h.b.apptNotes.setText(a.notes);
            h.b.apptNotes.setVisibility(a.notes.isEmpty() ? View.GONE : View.VISIBLE);
            h.b.apptCalendar.setOnClickListener(v -> addToCalendar(CareFragment.this, a));
            h.b.apptDirections.setVisibility(a.location.isEmpty() ? View.GONE : View.VISIBLE);
            h.b.apptDirections.setOnClickListener(v -> {
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(a.location))));
                } catch (ActivityNotFoundException ignored) {
                    // No maps app; the address is shown on the card.
                }
            });
        }

        @Override
        public int getItemCount() { return items.size(); }
    }
}
