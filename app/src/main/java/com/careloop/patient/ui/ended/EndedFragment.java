package com.careloop.patient.ui.ended;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.careloop.patient.Prefs;
import com.careloop.patient.R;
import com.careloop.patient.databinding.FragmentEndedBinding;
import com.careloop.patient.privacy.EndSummary;

import org.json.JSONObject;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;

/**
 * "Monitoring has ended": a banner that nothing is sent any more, and the totals EndSummary kept, behind View my
 * data. There is no way back into the rest of the app from here.
 */
public class EndedFragment extends Fragment {
    private FragmentEndedBinding binding;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentEndedBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        boolean stopped = Prefs.ENDED_STOPPED.equals(Prefs.get(requireContext()).endedReason());
        binding.endedReason.setText(stopped ? R.string.ended_body_stopped : R.string.ended_body_window);
        binding.endedView.setOnClickListener(v -> {
            boolean show = binding.endedSummary.getVisibility() != View.VISIBLE;
            if (show) fillSummary();
            binding.endedSummary.setVisibility(show ? View.VISIBLE : View.GONE);
            binding.endedView.setText(show ? R.string.ended_hide : R.string.ended_view);
        });
        binding.endedAgain.setOnClickListener(v -> {
            Prefs.get(requireContext()).clearEndedForNewEnrollment();
            androidx.navigation.fragment.NavHostFragment.findNavController(this).navigate(R.id.action_global_welcome);
        });
        binding.endedClose.setOnClickListener(v -> requireActivity().finishAndRemoveTask());
        requireActivity().getOnBackPressedDispatcher().addCallback(getViewLifecycleOwner(), new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() { requireActivity().finishAndRemoveTask(); }
        });
    }

    private void fillSummary() {
        LinearLayout box = binding.endedSummary;
        box.removeAllViews();
        JSONObject s = EndSummary.read(requireContext());
        if (s == null) {
            box.addView(value(getString(R.string.ended_none)));
            return;
        }
        DateTimeFormatter day = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM);
        row(R.string.ended_period, getString(R.string.ended_period_value,
                LocalDate.parse(s.optString("start")).format(day), LocalDate.parse(s.optString("end")).format(day),
                s.optInt("days")));
        String doctor = s.isNull("doctor") ? null : s.optString("doctor");
        String hospital = s.isNull("hospital") ? null : s.optString("hospital");
        if (doctor != null || hospital != null) {
            row(R.string.ended_team, doctor == null ? hospital : hospital == null ? doctor : doctor + ", " + hospital);
        }
        row(R.string.ended_doses, getString(R.string.ended_doses_value,
                s.optInt("doses_taken"), s.optInt("doses_skipped"), s.optInt("doses_missed")));
        int worn = s.optInt("worn_minutes");
        row(R.string.ended_wear, getString(R.string.ended_wear_value,
                worn >= 60 ? (worn / 60) + " h " + (worn % 60) + " min" : worn + " min", s.optInt("worn_days")));
        row(R.string.ended_messages, Integer.toString(s.optInt("messages")));
        long sync = s.optLong("last_sync_ms");
        row(R.string.ended_last_sync, sync <= 0 ? getString(R.string.ended_never)
                : DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
                        .format(Instant.ofEpochMilli(sync).atZone(ZoneId.systemDefault())));
    }

    private void row(int label, String text) {
        TextView l = new TextView(requireContext());
        l.setText(label);
        l.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_LabelMedium);
        l.setPadding(0, dp(12), 0, 0);
        binding.endedSummary.addView(l);
        binding.endedSummary.addView(value(text));
    }

    private TextView value(String text) {
        TextView v = new TextView(requireContext());
        v.setText(text);
        v.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyLarge);
        return v;
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
