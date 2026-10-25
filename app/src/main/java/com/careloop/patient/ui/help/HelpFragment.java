package com.careloop.patient.ui.help;

import android.content.Context;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.IdRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;

import com.careloop.patient.CareLoopApp;
import com.careloop.patient.Config;
import com.careloop.patient.R;
import com.careloop.patient.core.pack.SafetyRule;
import com.careloop.patient.core.plan.CarePlan;
import com.careloop.patient.data.LocalStore;
import com.careloop.patient.databinding.FragmentHelpBinding;
import com.careloop.patient.notify.Notifications;
import com.careloop.patient.ui.Links;
import com.careloop.patient.ui.Nav;

import java.util.List;

/** Help for a matched safety rule. Works with no network: everything comes from the saved pack. */
public class HelpFragment extends Fragment {
    private static final String ARG_RULE = "rule_id";

    public static Bundle args(String ruleId) {
        Bundle b = new Bundle();
        b.putString(ARG_RULE, ruleId);
        return b;
    }

    /**
     * After a check-in or a typed reading: opens Help for the most urgent matched rule from {@code from}. When
     * that screen is gone (the patient pressed Home or rotated before the answer came) Help cannot open there,
     * so the help notification comes instead of nothing. Returns false when no rule matched.
     */
    public static boolean open(Fragment from, Context app, List<SafetyRule> hits, @IdRes int action) {
        if (hits.isEmpty()) return false;
        if (!from.isAdded() || from.getView() == null || from.isStateSaved()) {
            Notifications.showHelp(app, hits.get(0));
        } else {
            Nav.go(from, action, args(hits.get(0).id));
        }
        return true;
    }

    private FragmentHelpBinding binding;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentHelpBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        String ruleId = getArguments() == null ? null : getArguments().getString(ARG_RULE);
        Context app = requireContext().getApplicationContext();
        Notifications.cancel(app, Config.NOTIF_SAFETY);
        binding.helpOk.setOnClickListener(v -> NavHostFragment.findNavController(this).popBackStack());
        binding.helpCall911.setOnClickListener(v -> Links.dial(this, "911"));
        CareLoopApp.db(() -> {
            CarePlan plan = LocalStore.get(app).carePlan();
            SafetyRule rule = null;
            if (plan != null) for (SafetyRule r : plan.safetyRules()) if (r.id != null && r.id.equals(ruleId)) rule = r;
            SafetyRule found = rule;
            CareLoopApp.main(() -> render(plan, found));
        });
    }

    private void render(CarePlan plan, SafetyRule rule) {
        if (binding == null) return;
        String show = rule == null ? SafetyRule.SHOW_CALL_CARE_TEAM : rule.show;
        boolean emergency = SafetyRule.SHOW_CALL_911.equals(show);
        boolean team = emergency || SafetyRule.SHOW_CALL_CARE_TEAM.equals(show);
        int defTitle = emergency ? R.string.help_911_title : team ? R.string.help_team_title : R.string.help_info_title;
        int defBody = emergency ? R.string.help_911_body : team ? R.string.help_team_body : R.string.help_info_body;
        binding.helpTitle.setText(rule != null && rule.title != null ? rule.title : getString(defTitle));
        binding.helpBody.setText(rule != null && rule.message != null ? rule.message : getString(defBody));
        binding.helpCall911.setVisibility(emergency ? View.VISIBLE : View.GONE);
        binding.helpIcon.setVisibility(team ? View.VISIBLE : View.GONE);
        if (team && plan != null && plan.careTeam.dialNumber() == null) {
            // No clinic number in the plan yet (the Backend sends no care team): say where to find it.
            binding.helpHours.setVisibility(View.VISIBLE);
            binding.helpHours.setText(R.string.help_call_team_unset);
        } else if (team && plan != null) {
            binding.helpCallTeam.setVisibility(View.VISIBLE);
            binding.helpCallTeam.setText(getString(R.string.help_call_team, plan.careTeam.hospital));
            binding.helpCallTeam.setOnClickListener(v -> Links.dial(this, plan.careTeam.dialNumber()));
            if (plan.careTeam.hours != null) {
                binding.helpHours.setVisibility(View.VISIBLE);
                binding.helpHours.setText(getString(R.string.help_hours, plan.careTeam.hours));
            }
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
