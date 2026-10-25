package com.careloop.patient.ui.checkin;

import android.content.Context;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;

import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.slider.Slider;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.careloop.patient.CareLoopApp;
import com.careloop.patient.R;
import com.careloop.patient.checkin.CheckIns;
import com.careloop.patient.core.pack.Answers;
import com.careloop.patient.core.pack.CheckInResponse;
import com.careloop.patient.core.pack.Question;
import com.careloop.patient.core.pack.SafetyRule;
import com.careloop.patient.core.plan.CarePlan;
import com.careloop.patient.data.LocalStore;
import com.careloop.patient.databinding.FragmentCheckInBinding;
import com.careloop.patient.databinding.ItemQuestionBinding;
import com.careloop.patient.ui.help.HelpFragment;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** The questions from every pack (without duplicates). The safety rules check the answers at once. */
public class CheckInFragment extends Fragment {
    /**
     * The answers so far, kept across a rotation or a dark mode switch. Only in memory: health answers are not
     * written to the saved state, so a process that is killed starts the check-in again.
     */
    public static final class Held extends androidx.lifecycle.ViewModel {
        final Answers answers = new Answers();
    }

    private FragmentCheckInBinding binding;
    private Answers answers;
    private final List<Question> questions = new ArrayList<>();
    private final Map<String, ItemQuestionBinding> cards = new HashMap<>();
    private boolean sending;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentCheckInBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        answers = new androidx.lifecycle.ViewModelProvider(this).get(Held.class).answers;
        Context app = requireContext().getApplicationContext();
        boolean asked = CheckInResponse.TRIGGER_CARE_TEAM.equals(CheckIns.trigger(app));
        binding.checkinIntro.setText(asked ? R.string.checkin_intro_asked : R.string.checkin_intro);
        binding.checkinSubmit.setOnClickListener(v -> submit());
        CareLoopApp.db(() -> {
            CarePlan plan = LocalStore.get(app).carePlan();
            CareLoopApp.main(() -> build(plan));
        });
    }

    private void build(CarePlan plan) {
        if (binding == null || plan == null) return;
        questions.clear();
        questions.addAll(plan.questions());
        binding.checkinQuestions.removeAllViews();
        cards.clear();
        if (questions.isEmpty()) {
            binding.checkinIntro.setText(R.string.checkin_no_questions);
            binding.checkinSubmit.setVisibility(View.GONE);
            return;
        }
        LayoutInflater inflater = getLayoutInflater();
        for (Question q : questions) {
            ItemQuestionBinding card = ItemQuestionBinding.inflate(inflater, binding.checkinQuestions, true);
            card.questionText.setText(q.text);
            cards.put(q.id, card);
            switch (q.type) {
                case Question.CHOICE: card.questionInput.addView(chips(q, false), fill()); break;
                case Question.MULTI: card.questionInput.addView(chips(q, true), fill()); break;
                case Question.NUMBER: card.questionInput.addView(number(q), fill()); break;
                case Question.TEXT: card.questionInput.addView(text(q), fill()); break;
                case Question.SCALE_0_3:
                    card.questionInput.addView(labelled(q, new int[] {R.string.checkin_scale_0, R.string.checkin_scale_1,
                            R.string.checkin_scale_2, R.string.checkin_scale_3}, new Object[] {0.0, 1.0, 2.0, 3.0}), fill());
                    break;
                case Question.YES_NO:
                    card.questionInput.addView(labelled(q, new int[] {R.string.checkin_yes, R.string.checkin_no},
                            new Object[] {Boolean.TRUE, Boolean.FALSE}), fill());
                    break;
                default: break;
            }
        }
    }

    private View chips(Question q, boolean multi) {
        ChipGroup g = new ChipGroup(requireContext());
        g.setSingleSelection(!multi);
        // After a rotation, the answer given before it. Read once: checking a chip below updates the answer.
        Object had = answers.get(q.id);
        for (String option : q.options) {
            Chip c = new Chip(requireContext(), null, com.google.android.material.R.attr.chipStyle);
            c.setText(option);
            c.setCheckable(true);
            c.setMinHeight((int) (48 * getResources().getDisplayMetrics().density));
            c.setOnCheckedChangeListener((btn, checked) -> {
                if (multi && checked) exclusiveNone(g, c);
                List<String> picked = new ArrayList<>();
                for (int i = 0; i < g.getChildCount(); i++) {
                    Chip x = (Chip) g.getChildAt(i);
                    if (x.isChecked()) picked.add(x.getText().toString());
                }
                if (picked.isEmpty()) answers.set(q.id, null);
                else answers.set(q.id, multi ? picked : picked.get(0));
                answered(q);
            });
            g.addView(c);
            if (multi ? had instanceof List && ((List<?>) had).contains(option) : option.equals(had)) c.setChecked(true);
        }
        return g;
    }

    /**
     * One chip per answer, for the Backend's scale_0_3 and yes_no questions: the patient sees words, and the answer
     * is the value at the same place (0 to 3, or true and false).
     */
    private View labelled(Question q, int[] labels, Object[] values) {
        ChipGroup g = new ChipGroup(requireContext());
        g.setSingleSelection(true);
        Object had = answers.get(q.id);   // after a rotation, the answer given before it
        for (int i = 0; i < labels.length; i++) {
            Object value = values[i];
            Chip c = new Chip(requireContext(), null, com.google.android.material.R.attr.chipStyle);
            c.setText(labels[i]);
            c.setCheckable(true);
            c.setMinHeight((int) (48 * getResources().getDisplayMetrics().density));
            c.setOnCheckedChangeListener((btn, checked) -> {
                if (checked) answers.set(q.id, value);
                else if (value.equals(answers.get(q.id))) answers.set(q.id, null);
                answered(q);
            });
            g.addView(c);
            if (value.equals(had)) c.setChecked(true);
        }
        return g;
    }

    /** "None" and the other options exclude each other. */
    private void exclusiveNone(ChipGroup g, Chip picked) {
        String none = getString(R.string.checkin_none_option);
        boolean pickedNone = none.equalsIgnoreCase(picked.getText().toString());
        for (int i = 0; i < g.getChildCount(); i++) {
            Chip x = (Chip) g.getChildAt(i);
            if (x == picked || !x.isChecked()) continue;
            boolean isNone = none.equalsIgnoreCase(x.getText().toString());
            if (pickedNone != isNone || pickedNone) x.setChecked(false);
        }
    }

    private View number(Question q) {
        boolean slider = q.min != null && q.max != null && q.max - q.min <= 20 && q.max > q.min;
        if (!slider) {
            TextInputLayout l = new TextInputLayout(requireContext());
            TextInputEditText e = new TextInputEditText(l.getContext());
            e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
            e.setMinHeight((int) (56 * getResources().getDisplayMetrics().density));
            l.setHint(q.unit == null ? getString(R.string.checkin_text_hint) : q.unit);
            l.addView(e);
            if (answers.get(q.id) instanceof Double) e.setText(plain((Double) answers.get(q.id)));
            e.addTextChangedListener(watcher(s -> {
                try {
                    answers.set(q.id, s.trim().isEmpty() ? null : Double.parseDouble(s.trim()));
                } catch (NumberFormatException ex) {
                    answers.set(q.id, null);
                }
                answered(q);
            }));
            return l;
        }
        LinearLayout col = new LinearLayout(requireContext());
        col.setOrientation(LinearLayout.VERTICAL);
        TextView value = new TextView(requireContext());
        value.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyLarge);
        value.setText(R.string.checkin_slider_hint);
        Slider s = new Slider(requireContext());
        s.setValueFrom(q.min.floatValue());
        s.setValueTo(q.max.floatValue());
        s.setStepSize(1f);
        s.setValue(q.min.floatValue());
        java.util.function.Consumer<Float> record = v -> {
            answers.set(q.id, (double) Math.round(v));
            value.setText(getString(R.string.checkin_number_value, String.format(Locale.getDefault(), "%d", Math.round(v))));
            answered(q);
        };
        s.addOnChangeListener((sl, v, fromUser) -> {
            if (fromUser) record.accept(v);
        });
        // A touch that leaves the value where it was (0 is a real answer) fires no change, so record it here too.
        s.addOnSliderTouchListener(new Slider.OnSliderTouchListener() {
            @Override public void onStartTrackingTouch(@NonNull Slider sl) {}
            @Override public void onStopTrackingTouch(@NonNull Slider sl) { record.accept(sl.getValue()); }
        });
        if (answers.get(q.id) instanceof Double) {
            float had = (float) Math.max(q.min, Math.min(q.max, (Double) answers.get(q.id)));
            s.setValue(had);
            value.setText(getString(R.string.checkin_number_value, String.format(Locale.getDefault(), "%d", Math.round(had))));
        }
        col.addView(s, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        col.addView(value);
        return col;
    }

    /** 7.0 as "7", 7.5 as "7.5", for a number answer put back in its field. */
    private static String plain(double v) {
        return v == Math.rint(v) ? Long.toString((long) v) : String.valueOf(v);   // the digits the field parses
    }

    private View text(Question q) {
        TextInputLayout l = new TextInputLayout(requireContext());
        l.setCounterEnabled(true);
        l.setCounterMaxLength(Answers.MAX_TEXT);
        TextInputEditText e = new TextInputEditText(l.getContext());
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        e.setMinHeight((int) (96 * getResources().getDisplayMetrics().density));
        e.setFilters(new android.text.InputFilter[] {new android.text.InputFilter.LengthFilter(Answers.MAX_TEXT)});
        l.setHint(R.string.checkin_text_hint);
        l.addView(e);
        if (answers.get(q.id) instanceof String) e.setText((String) answers.get(q.id));
        e.addTextChangedListener(watcher(s -> {
            answers.set(q.id, s.trim().isEmpty() ? null : s);
            answered(q);
        }));
        return l;
    }

    private static FrameLayout.LayoutParams fill() {
        return new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private interface OnText { void changed(String s); }

    private static TextWatcher watcher(OnText f) {
        return new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) { f.changed(s.toString()); }
        };
    }

    private void answered(Question q) {
        ItemQuestionBinding card = cards.get(q.id);
        if (card != null && answers.has(q.id)) card.questionError.setVisibility(View.GONE);
    }

    private void submit() {
        if (sending || binding == null) return;
        List<String> problems = answers.problems(questions);
        if (!problems.isEmpty()) {
            for (String id : problems) {
                ItemQuestionBinding card = cards.get(id);
                if (card != null) card.questionError.setVisibility(View.VISIBLE);
            }
            ItemQuestionBinding first = cards.get(problems.get(0));
            if (first != null) binding.checkinScroll.smoothScrollTo(0, first.getRoot().getTop());
            return;
        }
        sending = true;
        binding.checkinSubmit.setEnabled(false);
        Context app = requireContext().getApplicationContext();
        CareLoopApp.io(() -> {
            List<SafetyRule> hits = CheckIns.submit(app, answers);
            CareLoopApp.main(() -> done(app, hits));
        });
    }

    private void done(Context app, List<SafetyRule> hits) {
        CareLoopApp.notifyChanged();
        if (HelpFragment.open(this, app, hits, R.id.action_check_in_to_help)) return;
        if (binding == null || isStateSaved()) return;
        Snackbar.make(requireActivity().findViewById(android.R.id.content), R.string.checkin_thanks, Snackbar.LENGTH_LONG).show();
        NavHostFragment.findNavController(this).popBackStack();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        cards.clear();
        binding = null;
    }
}
