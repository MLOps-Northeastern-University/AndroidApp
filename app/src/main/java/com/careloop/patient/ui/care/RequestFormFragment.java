package com.careloop.patient.ui.care;

import android.content.Context;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;

import com.careloop.patient.CareLoopApp;
import com.careloop.patient.R;
import com.careloop.patient.core.api.PatientRequest;
import com.careloop.patient.databinding.FragmentRequestFormBinding;
import com.careloop.patient.requests.Requests;
import com.careloop.patient.ui.Format;
import com.careloop.patient.ui.Links;
import com.google.android.material.chip.Chip;
import com.google.android.material.datepicker.CalendarConstraints;
import com.google.android.material.datepicker.CompositeDateValidator;
import com.google.android.material.datepicker.DateValidatorPointForward;
import com.google.android.material.datepicker.MaterialDatePicker;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Ask for an appointment (or a call back). The patient says how soon, what it is about (a few tap-to-pick
 * topics, and words if they like), and up to three days that suit, each a morning or an afternoon, picked on a
 * calendar; the care team picks the time and the booking shows on Care. Saved to the outbox at once, then sent.
 */
public class RequestFormFragment extends Fragment {
    private static final String ARG_TYPE = "type";
    private static final String STATE_TIMES = "times";
    private static final String STATE_TOPICS = "topics";
    private static final String TAG_DAY = "day";
    static final LocalTime MORNING = LocalTime.of(10, 0), AFTERNOON = LocalTime.of(14, 0);
    /** How far ahead the calendar goes. */
    static final int DAYS_AHEAD = 60;
    private static final int TOPICS_MAX_LENGTH = 100;

    public static Bundle args(String type) {
        Bundle b = new Bundle();
        b.putString(ARG_TYPE, type);
        return b;
    }

    private FragmentRequestFormBinding binding;
    private boolean callBack;
    private final List<Instant> times = new ArrayList<>();
    private final Set<String> topics = new LinkedHashSet<>();
    private boolean sending;
    private boolean warnedUrgent;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentRequestFormBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        String type = getArguments() == null ? PatientRequest.APPOINTMENT
                : getArguments().getString(ARG_TYPE, PatientRequest.APPOINTMENT);
        callBack = PatientRequest.CALL_BACK.equals(type);
        if (savedInstanceState != null) {
            long[] saved = savedInstanceState.getLongArray(STATE_TIMES);
            if (saved != null) for (long ms : saved) times.add(Instant.ofEpochMilli(ms));
            ArrayList<String> t = savedInstanceState.getStringArrayList(STATE_TOPICS);
            if (t != null) topics.addAll(t);
        }
        binding.requestKind.setText(callBack ? R.string.request_title_call_back : R.string.request_title_appointment);
        binding.requestIntro.setText(callBack ? R.string.request_intro_call_back : R.string.request_intro_appointment);
        binding.requestSoonBox.setVisibility(callBack ? View.GONE : View.VISIBLE);
        binding.requestTimesTitle.setText(callBack ? R.string.request_times_call_back : R.string.request_times_appointment);
        binding.requestSend.setText(callBack ? R.string.request_send_call_back : R.string.request_send_appointment);
        // Arriving from the 911 screen already chose urgent: it was warned there.
        if (PatientRequest.URGENT_APPOINTMENT.equals(type) && savedInstanceState == null) {
            warnedUrgent = true;
            binding.requestSoon.check(R.id.request_soon_urgent);
        }
        binding.requestSoon.addOnButtonCheckedListener((g, id, checked) -> {
            if (checked && id == R.id.request_soon_urgent && !warnedUrgent) warnUrgent();
        });
        buildTopics();
        binding.requestAddDay.setOnClickListener(v -> pickDay());
        // A calendar that was open survives a rotation, but its listener does not.
        Fragment open = getChildFragmentManager().findFragmentByTag(TAG_DAY);
        if (open instanceof MaterialDatePicker) listen(castDay(open));
        renderPicks();
        binding.requestSend.setOnClickListener(v -> send());
    }

    @SuppressWarnings("unchecked")
    private static MaterialDatePicker<Long> castDay(Fragment f) { return (MaterialDatePicker<Long>) f; }

    @Override
    public void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        long[] ms = new long[times.size()];
        for (int i = 0; i < ms.length; i++) ms[i] = times.get(i).toEpochMilli();
        out.putLongArray(STATE_TIMES, ms);
        out.putStringArrayList(STATE_TOPICS, new ArrayList<>(topics));
    }

    private boolean urgent() {
        return !callBack && binding.requestSoon.getCheckedButtonId() == R.id.request_soon_urgent;
    }

    /** Urgent is for "in the next days", not for now: an emergency is a phone call. */
    private void warnUrgent() {
        warnedUrgent = true;
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.emergency_title)
                .setMessage(R.string.emergency_body)
                .setPositiveButton(R.string.emergency_call, (d, w) -> Links.dial(this, "911"))
                .setNegativeButton(R.string.request_not_emergency, null)
                .show();
    }

    private void buildTopics() {
        int[] labels = callBack
                ? new int[] {R.string.topic_medicine_question, R.string.topic_side_effects, R.string.topic_worse,
                        R.string.topic_results}
                : new int[] {R.string.topic_medicine_review, R.string.topic_worse, R.string.topic_side_effects,
                        R.string.topic_fall, R.string.topic_follow_up};
        binding.requestTopics.removeAllViews();
        for (int res : labels) {
            String label = getString(res);
            Chip c = new Chip(requireContext(), null, com.google.android.material.R.attr.chipStyle);
            // A filter chip: a tick and a filled colour once picked, so what is chosen is plain to see.
            c.setChipDrawable(com.google.android.material.chip.ChipDrawable.createFromAttributes(requireContext(), null,
                    0, com.google.android.material.R.style.Widget_Material3_Chip_Filter));
            c.setText(label);
            c.setCheckable(true);
            c.setCheckedIconVisible(true);
            c.setChecked(topics.contains(label));
            c.setMinHeight((int) (48 * getResources().getDisplayMetrics().density));
            c.setOnCheckedChangeListener((btn, on) -> {
                if (on) topics.add(label); else topics.remove(label);
                binding.requestReasonLayout.setError(null);
            });
            binding.requestTopics.addView(c);
        }
    }

    /**
     * The calendar: weekdays only, from tomorrow (today too for an urgent request or a call back), two months
     * ahead. A day picked asks morning or afternoon.
     */
    private void pickDay() {
        if (times.size() >= PatientRequest.MAX_PREFERRED_TIMES) {
            Snackbar.make(binding.getRoot(), R.string.request_times_full, Snackbar.LENGTH_SHORT).show();
            return;
        }
        LocalDate first = LocalDate.now();
        if (!callBack && !urgent()) first = first.plusDays(1);   // a routine visit is not today
        long from = first.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli();
        long to = first.plusDays(DAYS_AHEAD).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli();
        CalendarConstraints constraints = new CalendarConstraints.Builder()
                .setStart(from)
                .setEnd(to)
                .setOpenAt(from)
                .setValidator(CompositeDateValidator.allOf(Arrays.asList(
                        DateValidatorPointForward.from(from), new WeekdaysValidator())))
                .build();
        MaterialDatePicker<Long> picker = MaterialDatePicker.Builder.datePicker()
                .setTitleText(callBack ? R.string.request_pick_day_call : R.string.request_pick_day_title)
                .setCalendarConstraints(constraints)
                .build();
        listen(picker);
        picker.show(getChildFragmentManager(), TAG_DAY);
    }

    private void listen(MaterialDatePicker<Long> picker) {
        picker.addOnPositiveButtonClickListener(ms ->
                partOfDay(Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()));
    }

    /** Morning or afternoon on that day. One already past today is not offered. */
    private void partOfDay(LocalDate day) {
        if (!isAdded()) return;
        ZoneId zone = ZoneId.systemDefault();
        Instant morning = day.atTime(MORNING).atZone(zone).toInstant();
        Instant afternoon = day.atTime(AFTERNOON).atZone(zone).toInstant();
        Instant now = Instant.now();
        List<CharSequence> labels = new ArrayList<>();
        List<Instant> slots = new ArrayList<>();
        if (morning.isAfter(now)) {
            labels.add(getString(R.string.request_morning_long));
            slots.add(morning);
        }
        if (afternoon.isAfter(now)) {
            labels.add(getString(R.string.request_afternoon_long));
            slots.add(afternoon);
        }
        if (slots.isEmpty()) return;
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(Format.dayDate(day))
                .setItems(labels.toArray(new CharSequence[0]), (d, which) -> add(slots.get(which)))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void add(Instant at) {
        if (times.contains(at) || times.size() >= PatientRequest.MAX_PREFERRED_TIMES) return;
        times.add(at);
        times.sort(Instant::compareTo);
        renderPicks();
    }

    /** The picks as chips with an x, and the button while there is room for another. */
    private void renderPicks() {
        if (binding == null) return;
        binding.requestPicks.removeAllViews();
        ZoneId zone = ZoneId.systemDefault();
        for (Instant at : times) {
            java.time.ZonedDateTime z = at.atZone(zone);
            String label = Format.dayDate(z.toLocalDate()) + " · " + getString(z.getHour() < 12
                    ? R.string.request_morning_lower : R.string.request_afternoon_lower);
            Chip c = new Chip(requireContext());
            c.setText(label);
            c.setCloseIconVisible(true);
            c.setCloseIconContentDescription(getString(R.string.request_remove_pick, label));
            c.setMinHeight((int) (48 * getResources().getDisplayMetrics().density));
            c.setOnCloseIconClickListener(v -> {
                times.remove(at);
                renderPicks();
            });
            binding.requestPicks.addView(c);
        }
        binding.requestPicks.setVisibility(times.isEmpty() ? View.GONE : View.VISIBLE);
        boolean room = times.size() < PatientRequest.MAX_PREFERRED_TIMES;
        binding.requestAddDay.setVisibility(room ? View.VISIBLE : View.GONE);
        binding.requestAddDay.setText(times.isEmpty() ? R.string.request_pick_day : R.string.request_pick_another_day);
        binding.requestTimesHint.setText(times.isEmpty() ? getString(R.string.request_times_none)
                : getResources().getQuantityString(R.plurals.request_times_picked, times.size(), times.size(),
                PatientRequest.MAX_PREFERRED_TIMES));
    }

    /** "Medicine review, Side effects. Since Monday my hands shake more." */
    static String reason(Set<String> topics, String words) {
        String picked = TextUtils.join(", ", topics);
        if (picked.length() > TOPICS_MAX_LENGTH) picked = picked.substring(0, TOPICS_MAX_LENGTH);
        if (picked.isEmpty()) return words;
        return words.isEmpty() ? picked : picked + ". " + words;
    }

    private void send() {
        if (sending || binding == null) return;
        CharSequence text = binding.requestReason.getText();
        String words = text == null ? "" : text.toString().trim();
        String reason = reason(topics, words);
        if (reason.isEmpty()) {
            binding.requestReasonLayout.setError(getString(R.string.request_reason_needed));
            return;
        }
        binding.requestReasonLayout.setError(null);
        sending = true;
        binding.requestSend.setEnabled(false);
        String type = callBack ? PatientRequest.CALL_BACK
                : urgent() ? PatientRequest.URGENT_APPOINTMENT : PatientRequest.APPOINTMENT;
        Context app = requireContext().getApplicationContext();
        List<Instant> chosen = new ArrayList<>(times);
        CareLoopApp.io(() -> {
            Requests.create(app, type, reason, chosen);
            CareLoopApp.main(() -> {
                if (binding == null) return;
                Snackbar.make(requireActivity().findViewById(android.R.id.content),
                        callBack ? R.string.request_saved_call_back : R.string.request_saved_appointment,
                        Snackbar.LENGTH_LONG).show();
                NavHostFragment.findNavController(this).popBackStack(R.id.careFragment, false);
            });
        });
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
