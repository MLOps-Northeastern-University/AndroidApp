package com.careloop.patient.ui.onboarding;

import android.content.Context;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;

import com.google.android.material.color.MaterialColors;
import com.careloop.patient.CareLoopApp;
import com.careloop.patient.R;
import com.careloop.patient.core.plan.CarePlan;
import com.careloop.patient.data.LocalStore;
import com.careloop.patient.databinding.FragmentHealthAccessBinding;
import com.careloop.patient.databinding.ItemAccessRowBinding;
import com.careloop.patient.health.HealthConnectGateway;
import com.careloop.patient.health.HealthPerms;
import com.careloop.patient.ui.Format;
import com.careloop.patient.ui.Links;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** One row per pack metric, plus background reading. Only these are requested. */
public class HealthAccessFragment extends Fragment {
    private FragmentHealthAccessBinding binding;
    private ActivityResultLauncher<String[]> launcher;
    private final List<String> metrics = new ArrayList<>();
    private final List<ItemAccessRowBinding> rows = new ArrayList<>();
    private ItemAccessRowBinding backgroundRow;
    private int launches;

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null) launches = savedInstanceState.getInt("launches", 0);
        launcher = registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(),
                (Map<String, Boolean> result) -> refresh());
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt("launches", launches);
    }

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentHealthAccessBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        binding.accessAllow.setEnabled(false);
        binding.accessAllow.setOnClickListener(v -> {
            launcher.launch(HealthPerms.request(metrics));
            launches++;
        });
        binding.accessOpenHc.setOnClickListener(v -> Links.openHealthConnect(this));
        binding.accessContinue.setOnClickListener(v ->
                NavHostFragment.findNavController(this).navigate(R.id.action_health_access_to_notifications));
        Context app = requireContext().getApplicationContext();
        CareLoopApp.db(() -> {
            CarePlan p = LocalStore.get(app).carePlan();
            CareLoopApp.main(() -> build(p));
        });
    }

    private void build(CarePlan plan) {
        if (binding == null || plan == null) return;
        metrics.clear();
        metrics.addAll(plan.metrics());
        rows.clear();
        binding.accessList.removeAllViews();
        LayoutInflater inflater = getLayoutInflater();
        for (String m : metrics) {
            ItemAccessRowBinding row = ItemAccessRowBinding.inflate(inflater, binding.accessList, true);
            row.accessRowName.setText(Format.metric(requireContext(), m));
            rows.add(row);
        }
        backgroundRow = ItemAccessRowBinding.inflate(inflater, binding.accessList, true);
        backgroundRow.accessRowName.setText(R.string.access_background);
        refresh();
    }

    @Override
    public void onResume() {
        super.onResume();
        refresh();
    }

    private void refresh() {
        if (!isAdded() || binding == null || backgroundRow == null) return;
        Context ctx = requireContext();
        HealthConnectGateway hc = new HealthConnectGateway(ctx);
        boolean available = hc.isAvailable();
        binding.accessBody.setText(available ? R.string.access_body : R.string.access_unavailable);
        binding.accessAllow.setEnabled(available);
        int allowed = 0;
        for (int i = 0; i < metrics.size(); i++) {
            boolean ok = hc.hasPermission(HealthPerms.forMetric(metrics.get(i)));
            if (ok) allowed++;
            status(rows.get(i), ok);
        }
        boolean bg = hc.hasPermission(HealthPerms.READ_IN_BACKGROUND);
        if (bg) allowed++;
        status(backgroundRow, bg);
        int total = metrics.size() + 1;
        binding.accessCount.setText(getString(R.string.access_count, allowed, total));
        binding.accessContinue.setText(allowed == 0 ? R.string.access_skip : R.string.access_continue);
        binding.accessOpenHc.setVisibility(allowed < total && launches >= 2 ? View.VISIBLE : View.GONE);
    }

    private void status(ItemAccessRowBinding row, boolean ok) {
        int on = MaterialColors.getColor(binding.getRoot(), com.google.android.material.R.attr.colorPrimary);
        int off = MaterialColors.getColor(binding.getRoot(), com.google.android.material.R.attr.colorOnSurfaceVariant);
        row.accessRowStatus.setText(ok ? R.string.access_allowed : R.string.access_not_allowed);
        row.accessRowStatus.setTextColor(ok ? on : off);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        rows.clear();
        backgroundRow = null;
        binding = null;
    }
}
