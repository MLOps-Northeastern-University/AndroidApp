package com.careloop.patient.ui.care;

import android.content.Context;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;

import com.careloop.patient.CareLoopApp;
import com.careloop.patient.R;
import com.careloop.patient.core.api.PatientRequest;
import com.careloop.patient.databinding.FragmentRequestFormBinding;
import com.careloop.patient.databinding.ItemCareRowBinding;
import com.careloop.patient.requests.Requests;
import com.careloop.patient.ui.Format;
import com.careloop.patient.ui.Links;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipDrawable;
import com.google.android.material.color.MaterialColors;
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
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Ask for an appointment (or a call back) in three short steps, one question at a time: what is it about (tap-to-pick
 * topics, words if they like, and whether it is urgent), when suits (up to three days on a calendar, each a morning
 * or an afternoon), then check and send. The care team picks the time; the booking shows on Care. Saved to the
 * outbox at once, then sent.
 */
public class RequestFormFragment extends Fragment {
    private static final String ARG_TYPE = "type";
    private static final String STATE_TIMES = "times";
    private static final String STATE_TOPICS = "topics";
    private static final String STATE_STEP = "step";
    private static final String TAG_DAY = "day";
    static final int STEP_ABOUT = 0, STEP_WHEN = 1, STEP_CHECK = 2, STEPS = 3;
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
    private int step = STEP_ABOUT;
    private boolean sending;
    private boolean warnedUrgent;
    private OnBackPressedCallback backStep;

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
            step = savedInstanceState.getInt(STATE_STEP, STEP_ABOUT);
        }
        binding.requestKind.setText(callBack ? R.string.request_title_call_back : R.string.request_title_appointment);
        binding.requestIntro.setText(callBack ? R.string.request_intro_call_back : R.string.request_intro_appointment);
        binding.requestTimesTitle.setText(callBack ? R.string.request_times_call_back : R.string.request_times_appointment);
        binding.requestUrgent.setVisibility(callBack ? View.GONE : View.VISIBLE);
        // Arriving from the 911 screen already chose urgent: it was warned there.
        if (PatientRequest.URGENT_APPOINTMENT.equals(type) && savedInstanceState == null) {
            warnedUrgent = true;
            binding.requestUrgent.setChecked(true);
        }
        binding.requestUrgent.setOnCheckedChangeListener((b, on) -> {
            if (on && !warnedUrgent) warnUrgent();
        });
        buildTopics();
        binding.requestAddDay.setOnClickListener(v -> pickDay());
        Fragment open = getChildFragmentManager().findFragmentByTag(TAG_DAY);   // a calendar open over a rotation
        if (open instanceof MaterialDatePicker) listen(castDay(open));
        binding.requestBack.setOnClickListener(v -> go(step - 1));
        binding.requestSend.setOnClickListener(v -> next());
        backStep = new OnBackPressedCallback(false) {
            @Override public void handleOnBackPressed() { go(step - 1); }
        };
        requireActivity().getOnBackPressedDispatcher().addCallback(getViewLifecycleOwner(), backStep);
        renderPicks();
        show(step, false);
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
        out.putInt(STATE_STEP, step);
    }

    // ---- Steps ----

    private void next() {
        if (step == STEP_ABOUT && reason().isEmpty()) {
            binding.requestReasonLayout.setError(getString(R.string.request_reason_needed));
            return;
        }
        if (step < STEP_CHECK) go(step + 1);
        else send();
    }

    private void go(int to) {
        if (to < STEP_ABOUT) return;
        show(to, to > step);
    }

    private void show(int to, boolean forward) {
        step = to;
        View[] pages = {binding.stepAbout, binding.stepWhen, binding.stepCheck};
        for (int i = 0; i < pages.length; i++) pages[i].setVisibility(i == step ? View.VISIBLE : View.GONE);
        if (step == STEP_CHECK) renderCheck();
        binding.requestProgress.setProgressCompat(step + 1, true);
        binding.requestStep.setText(getString(R.string.request_step_of, step + 1, STEPS));
        binding.requestBack.setVisibility(step == STEP_ABOUT ? View.INVISIBLE : View.VISIBLE);
        binding.requestSend.setText(step < STEP_CHECK ? getString(R.string.request_next)
                : getString(callBack ? R.string.request_send_call_back : R.string.request_send_appointment));
        backStep.setEnabled(step > STEP_ABOUT);
        binding.requestScroll.scrollTo(0, 0);
        View page = pages[step];
        if (android.animation.ValueAnimator.areAnimatorsEnabled()) {
            float dx = (forward ? 1 : -1) * 24 * getResources().getDisplayMetrics().density;
            page.setAlpha(0f);
            page.setTranslationX(dx);
            page.animate().alpha(1f).translationX(0f).setDuration(220).setInterpolator(new DecelerateInterpolator()).start();
        }
    }

    // ---- Step 1: what about ----

    private boolean urgent() { return !callBack && binding.requestUrgent.isChecked(); }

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
            c.setChipDrawable(ChipDrawable.createFromAttributes(requireContext(), null, 0,
                    com.google.android.material.R.style.Widget_Material3_Chip_Filter));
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

    private String reason() {
        CharSequence text = binding.requestReason.getText();
        return reason(topics, text == null ? "" : text.toString().trim());
    }

    /** "Medicine review, Side effects. Since Monday my hands shake more." */
    static String reason(Set<String> topics, String words) {
        String picked = TextUtils.join(", ", topics);
        if (picked.length() > TOPICS_MAX_LENGTH) picked = picked.substring(0, TOPICS_MAX_LENGTH);
        if (picked.isEmpty()) return words;
        return words.isEmpty() ? picked : picked + ". " + words;
    }

    // ---- Step 2: when suits ----

    /**
     * The calendar: weekdays only, from tomorrow (today too for an urgent request or a call back), two months
     * ahead. A day picked asks morning or afternoon.
     */
    private void pickDay() {
        if (times.size() >= PatientRequest.MAX_PREFERRED_TIMES) return;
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

    private String pickLabel(Instant at) {
        ZonedDateTime z = at.atZone(ZoneId.systemDefault());
        return Format.dayDate(z.toLocalDate()) + " · " + getString(z.getHour() < 12
                ? R.string.request_morning_lower : R.string.request_afternoon_lower);
    }

    /** The picks as chips with an x, and the button while there is room for another. */
    private void renderPicks() {
        if (binding == null) return;
        binding.requestPicks.removeAllViews();
        for (Instant at : times) {
            String label = pickLabel(at);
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
        binding.requestTimesHint.setText(times.isEmpty() ? getString(callBack ? R.string.request_times_none_call
                : R.string.request_times_none) : getResources().getQuantityString(R.plurals.request_times_picked,
                times.size(), times.size(), PatientRequest.MAX_PREFERRED_TIMES));
    }

    // ---- Step 3: check and send ----

    private void renderCheck() {
        ViewGroup rows = binding.checkRows;
        rows.removeAllViews();
        checkRow(rows, R.drawable.ic_people, getString(R.string.request_check_about), reason(), STEP_ABOUT);
        StringBuilder when = new StringBuilder();
        for (Instant at : times) {
            if (when.length() > 0) when.append('\n');
            when.append(pickLabel(at));
        }
        checkRow(rows, R.drawable.ic_event, getString(R.string.request_check_when),
                when.length() == 0 ? getString(R.string.request_check_any_time) : when, STEP_WHEN);
        if (urgent()) checkRow(rows, R.drawable.ic_call, getString(R.string.request_check_urgent),
                getString(R.string.request_check_urgent_detail), STEP_ABOUT);
        binding.checkNext.setText(callBack ? R.string.request_check_next_call : R.string.request_check_next_appointment);
    }

    private void checkRow(ViewGroup into, @DrawableRes int icon, String title, CharSequence detail, int change) {
        if (into.getChildCount() > 0) {
            View line = new View(requireContext());
            line.setBackgroundColor(MaterialColors.getColor(into, com.google.android.material.R.attr.colorOutlineVariant));
            into.addView(line, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));
        }
        ItemCareRowBinding r = ItemCareRowBinding.inflate(getLayoutInflater(), into, true);
        r.rowIcon.setImageResource(icon);
        r.rowTitle.setText(title);
        r.rowDetail.setText(detail);
        r.rowDetail.setMaxLines(6);
        r.rowStatus.setVisibility(View.VISIBLE);
        r.rowStatus.setText(R.string.request_change);
        r.rowStatus.setTextColor(MaterialColors.getColor(r.getRoot(), androidx.appcompat.R.attr.colorPrimary));
        r.getRoot().setContentDescription(getString(R.string.request_change_what, title, detail));
        r.getRoot().setOnClickListener(v -> go(change));
    }

    private void send() {
        if (sending || binding == null) return;
        String reason = reason();
        if (reason.isEmpty()) {
            go(STEP_ABOUT);
            return;
        }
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
