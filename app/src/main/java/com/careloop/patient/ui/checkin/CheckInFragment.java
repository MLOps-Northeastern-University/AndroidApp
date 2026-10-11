package com.careloop.patient.ui.checkin;

import android.Manifest;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.speech.SpeechRecognizer;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.fragment.NavHostFragment;

import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipDrawable;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.snackbar.Snackbar;
import com.careloop.patient.Prefs;
import com.careloop.patient.R;
import com.careloop.patient.core.CheckInQuestions;
import com.careloop.patient.core.CheckInTriage;
import com.careloop.patient.data.CarePlan;
import com.careloop.patient.databinding.FragmentCheckInBinding;
import com.careloop.patient.databinding.ItemQuestionChoiceBinding;
import com.careloop.patient.databinding.ItemQuestionSliderBinding;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class CheckInFragment extends Fragment implements VoiceCheckInController.Listener {
    private FragmentCheckInBinding binding;
    private CheckInViewModel vm;
    private ActivityResultLauncher<String> micLauncher;
    private VoiceCheckInController voice;
    private String careTeamName = "";
    private boolean hasIncision;
    private List<String> questions = new ArrayList<>();
    private final Map<String, View> blocks = new HashMap<>();
    private final Map<String, Map<Integer, Integer>> chipToValue = new HashMap<>();   // question -> chip id -> value
    private final Map<String, Map<Integer, Integer>> valueToChip = new HashMap<>();   // question -> value -> chip id
    private ItemQuestionSliderBinding pain;
    private boolean binding2;   // true while answers are being pushed into views (ignore listeners)

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        micLauncher = registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
            if (!isAdded() || binding == null) return;
            if (granted) startVoice(); else Snackbar.make(binding.getRoot(), R.string.voice_mic_denied, Snackbar.LENGTH_LONG).show();
        });
    }

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentCheckInBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        vm = new ViewModelProvider(this).get(CheckInViewModel.class);
        binding.ciToolbar.setNavigationOnClickListener(v -> NavHostFragment.findNavController(this).navigateUp());
        binding.ciCall911.setOnClickListener(v -> dial911());
        binding.ciDoneCall911.setOnClickListener(v -> dial911());
        binding.ciSend.setOnClickListener(v -> {
            binding.ciSend.setEnabled(false);
            stopVoice();
            vm.submit(askedAnswers(), vm.voiceUsed() ? "voice" : "tap");
        });
        binding.ciDoneButton.setOnClickListener(v -> NavHostFragment.findNavController(this).navigateUp());
        binding.ciVoiceStart.setOnClickListener(v -> onVoiceStart());
        binding.ciVoicePanel.voiceStop.setOnClickListener(v -> {
            stopVoice();
            binding.ciVoicePanel.getRoot().setVisibility(View.GONE);
            clearHighlights();
        });

        boolean english = "en".equals(Locale.getDefault().getLanguage());
        boolean voiceOk = Prefs.get(requireContext()).isVoiceEnabled()
                && SpeechRecognizer.isOnDeviceRecognitionAvailable(requireContext()) && english;
        binding.ciVoiceCard.setVisibility(voiceOk ? View.VISIBLE : View.GONE);

        vm.plan().observe(getViewLifecycleOwner(), this::bindPlan);
        vm.outcome().observe(getViewLifecycleOwner(), this::showDone);
    }

    private void bindPlan(CarePlan p) {
        if (!isAdded() || binding == null || p == null) return;
        careTeamName = p.careTeamName;
        binding.ciIntro.setText(getString(R.string.ci_intro, p.careTeamName));
        List<String> qs = CheckInQuestions.forPlan(p.procedureGroup, p.hasIncision, p.checkInQuestions);
        if (qs.equals(questions) && hasIncision == p.hasIncision) return;
        questions = qs;
        hasIncision = p.hasIncision;
        buildQuestions();
        update();
    }

    private void buildQuestions() {
        binding.ciQuestions.removeAllViews();
        blocks.clear();
        chipToValue.clear();
        valueToChip.clear();
        pain = null;
        LayoutInflater inf = getLayoutInflater();
        binding2 = true;
        for (String id : questions) {
            if (CheckInQuestions.PAIN.equals(id)) {
                ItemQuestionSliderBinding b = ItemQuestionSliderBinding.inflate(inf, binding.ciQuestions, false);
                b.qLabel.setText(VoiceCheckInController.labelRes(id));
                Integer v = vm.answers().get(id);
                if (v != null) b.qSlider.setValue(v);
                b.qValue.setText(v == null ? getString(R.string.ci_pain_unset) : getString(R.string.ci_pain_value, v));
                b.qSlider.addOnChangeListener((slider, value, fromUser) -> {
                    if (binding2 || !fromUser) return;
                    int n = Math.round(value);
                    vm.setAnswer(id, n, false);
                    b.qValue.setText(getString(R.string.ci_pain_value, n));
                    update();
                });
                pain = b;
                blocks.put(id, b.getRoot());
                binding.ciQuestions.addView(b.getRoot());
            } else {
                ItemQuestionChoiceBinding b = ItemQuestionChoiceBinding.inflate(inf, binding.ciQuestions, false);
                b.qLabel.setText(VoiceCheckInController.labelRes(id));
                int[] labels = VoiceCheckInController.chipRes(id);
                Map<Integer, Integer> c2v = new HashMap<>();
                Map<Integer, Integer> v2c = new HashMap<>();
                for (int value = 0; value < labels.length; value++) {
                    Chip chip = new Chip(requireContext());
                    chip.setChipDrawable(ChipDrawable.createFromAttributes(requireContext(), null, 0,
                            com.google.android.material.R.style.Widget_Material3_Chip_Filter));
                    chip.setId(View.generateViewId());
                    chip.setText(labels[value]);
                    chip.setCheckable(true);
                    chip.setCheckedIconVisible(true);
                    chip.setTextAppearance(resolveAttrStyle(com.google.android.material.R.attr.textAppearanceBodyLarge));
                    b.qGroup.addView(chip);
                    c2v.put(chip.getId(), value);
                    v2c.put(value, chip.getId());
                }
                chipToValue.put(id, c2v);
                valueToChip.put(id, v2c);
                Integer v = vm.answers().get(id);
                if (v != null && v2c.containsKey(v)) b.qGroup.check(v2c.get(v));
                b.qGroup.setOnCheckedStateChangeListener((group, ids) -> {
                    if (binding2) return;
                    if (ids.isEmpty()) vm.clearAnswer(id); else vm.setAnswer(id, c2v.get(ids.get(0)), false);
                    update();
                });
                blocks.put(id, b.getRoot());
                binding.ciQuestions.addView(b.getRoot());
            }
        }
        binding2 = false;
    }

    private int resolveAttrStyle(int attr) {
        TypedValue tv = new TypedValue();
        requireContext().getTheme().resolveAttribute(attr, tv, true);
        return tv.resourceId;
    }

    private Map<String, Integer> askedAnswers() {
        Map<String, Integer> out = new LinkedHashMap<>();
        for (String id : questions) {
            Integer v = vm.answers().get(id);
            if (v != null) out.put(id, v);
        }
        return out;
    }

    private void update() {
        if (!isAdded() || binding == null) return;
        int banner = CheckInTriage.banner(askedAnswers(), hasIncision);
        if (banner == CheckInTriage.BANNER_EMERGENCY) {
            binding.ciBanner.setVisibility(View.VISIBLE);
            binding.ciBannerText.setText(R.string.ci_emergency);
            binding.ciCall911.setVisibility(View.VISIBLE);
        } else if (banner == CheckInTriage.BANNER_INFECTION) {
            binding.ciBanner.setVisibility(View.VISIBLE);
            binding.ciBannerText.setText(R.string.ci_infection);
            binding.ciCall911.setVisibility(View.GONE);
        } else if (banner == CheckInTriage.BANNER_DIZZY) {
            binding.ciBanner.setVisibility(View.VISIBLE);
            binding.ciBannerText.setText(R.string.ci_dizzy);
            binding.ciCall911.setVisibility(View.GONE);
        } else {
            binding.ciBanner.setVisibility(View.GONE);
        }
        boolean all = !questions.isEmpty() && askedAnswers().size() == questions.size();
        binding.ciSend.setEnabled(all && vm.outcome().getValue() == null);
        binding.ciHint.setText(getResources().getQuantityString(R.plurals.ci_answer_all_n, questions.size(), questions.size()));
        binding.ciHint.setVisibility(all ? View.INVISIBLE : View.VISIBLE);
    }

    // Voice

    private void onVoiceStart() {
        if (requireContext().checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            micLauncher.launch(Manifest.permission.RECORD_AUDIO);
            return;
        }
        startVoice();
    }

    private void startVoice() {
        List<String> unanswered = new ArrayList<>();
        for (String id : questions) if (!vm.answers().containsKey(id)) unanswered.add(id);
        if (unanswered.isEmpty()) return;
        stopVoice();
        binding.ciVoicePanel.getRoot().setVisibility(View.VISIBLE);
        binding.ciVoicePanel.voiceTranscript.setText("");
        binding.ciVoicePanel.voiceProgress.setVisibility(View.VISIBLE);
        voice = new VoiceCheckInController(requireContext(), this);
        voice.start(unanswered);
    }

    private void stopVoice() {
        if (voice != null) {
            voice.stop();
            voice = null;
        }
    }

    private void highlight(String id, int colorAttr) {
        clearHighlights();
        View block = blocks.get(id);
        if (block == null) return;
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 12, getResources().getDisplayMetrics()));
        bg.setColor(MaterialColors.getColor(block, colorAttr));
        block.setBackground(bg);
        binding.getRoot().post(() -> {
            if (binding == null) return;
            block.getParent().requestChildFocus(block, block);
        });
    }

    private void clearHighlights() {
        for (View v : blocks.values()) v.setBackground(null);
    }

    @Override
    public void onQuestionStarted(String questionId) {
        if (binding == null) return;
        highlight(questionId, com.google.android.material.R.attr.colorSecondaryContainer);
        binding.ciVoicePanel.voiceState.setText(R.string.voice_asking);
    }

    @Override
    public void onListening(String questionId) {
        if (binding == null) return;
        binding.ciVoicePanel.voiceState.setText(R.string.voice_listening);
    }

    @Override
    public void onHeard(String questionId, String transcript, int value) {
        if (binding == null) return;
        binding2 = true;
        if (CheckInQuestions.PAIN.equals(questionId) && pain != null) {
            pain.qSlider.setValue(value);
            pain.qValue.setText(getString(R.string.ci_pain_value, value));
        } else {
            View block = blocks.get(questionId);
            Map<Integer, Integer> v2c = valueToChip.get(questionId);
            if (block != null && v2c != null && v2c.containsKey(value)) {
                ItemQuestionChoiceBinding.bind(block).qGroup.check(v2c.get(value));
            }
        }
        binding2 = false;
        vm.setAnswer(questionId, value, true);
        binding.ciVoicePanel.voiceTranscript.setText(getString(R.string.voice_heard, transcript));
        update();
    }

    @Override
    public void onNeedTap(String questionId) {
        if (binding == null) return;
        binding.ciVoicePanel.voiceState.setText(R.string.voice_please_tap);
        highlight(questionId, com.google.android.material.R.attr.colorTertiaryContainer);
    }

    @Override
    public void onEmergency() {
        if (binding == null) return;
        binding.ciVoicePanel.getRoot().setVisibility(View.GONE);
        clearHighlights();
        update();
        binding.getRoot().announceForAccessibility(getString(R.string.ci_emergency));
    }

    @Override
    public void onFinished() {
        if (binding == null) return;
        binding.ciVoicePanel.getRoot().setVisibility(View.GONE);
        clearHighlights();
        binding.ciHint.setVisibility(View.VISIBLE);
        binding.ciHint.setText(R.string.voice_done);
    }

    @Override
    public void onUnavailable(int messageRes) {
        if (binding == null) return;
        binding.ciVoicePanel.getRoot().setVisibility(View.GONE);
        clearHighlights();
        Snackbar.make(binding.getRoot(), messageRes, Snackbar.LENGTH_LONG).show();
    }

    private void showDone(Integer outcome) {
        if (!isAdded() || binding == null || outcome == null) return;
        stopVoice();
        binding.ciForm.setVisibility(View.GONE);
        binding.ciDone.setVisibility(View.VISIBLE);
        int bodyRes;
        if (outcome == CheckInTriage.OUTCOME_EMERGENCY) {
            bodyRes = R.string.ci_sent_emergency;
        } else if (outcome == CheckInTriage.OUTCOME_CALL_TODAY) {
            bodyRes = R.string.ci_sent_call;
        } else {
            bodyRes = R.string.ci_sent_routine;
        }
        binding.ciDoneBody.setText(getString(bodyRes, careTeamName));
        binding.ciDoneCall911.setVisibility(outcome == CheckInTriage.OUTCOME_EMERGENCY ? View.VISIBLE : View.GONE);
    }

    private void dial911() {
        try {
            startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:911")));
        } catch (ActivityNotFoundException ignored) {
            // No dialer on this device; the banner text still tells the patient to call.
        }
    }

    @Override
    public void onPause() {
        super.onPause();
        stopVoice();
        if (binding != null) binding.ciVoicePanel.getRoot().setVisibility(View.GONE);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        stopVoice();
        blocks.clear();
        pain = null;
        binding = null;
    }
}
