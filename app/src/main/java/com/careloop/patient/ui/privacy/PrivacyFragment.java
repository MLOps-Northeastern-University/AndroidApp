package com.careloop.patient.ui.privacy;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.os.Bundle;
import android.speech.SpeechRecognizer;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.NavController;
import androidx.navigation.fragment.NavHostFragment;

import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.careloop.patient.BuildConfig;
import com.careloop.patient.Config;
import com.careloop.patient.CareLoopApp;
import com.careloop.patient.Prefs;
import com.careloop.patient.R;
import com.careloop.patient.core.DataQuality;
import com.careloop.patient.databinding.FragmentPrivacyBinding;
import com.careloop.patient.databinding.ItemAccessRowBinding;
import com.careloop.patient.debugtools.DemoSeeder;
import com.careloop.patient.health.DataQualityProbe;
import com.careloop.patient.privacy.VaultShredder;
import com.careloop.patient.sync.SyncCoordinator;
import com.careloop.patient.ui.care.ReminderTimesDialog;
import com.careloop.patient.ui.onboarding.HealthAccessFragment;
import com.careloop.patient.ui.today.TodayFragment;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class PrivacyFragment extends Fragment {
    private FragmentPrivacyBinding binding;
    private PrivacyViewModel vm;
    private final List<HealthAccessFragment.AccessItem> dataItems = new ArrayList<>();
    private final List<ItemAccessRowBinding> rows = new ArrayList<>();
    private ActivityResultLauncher<String[]> writeLauncher;
    private ActivityResultLauncher<String[]> backgroundLauncher;
    private final List<ItemAccessRowBinding> dqRows = new ArrayList<>();
    private List<String> dqCodes = new ArrayList<>();
    private String dqWatchPackage;

    /** Data check rows, in display order, with the problem code each row stands for. */
    private static final String[] DQ_CODES = {
            DataQuality.HC_UNAVAILABLE, DataQuality.NO_STEPS_PERMISSION, DataQuality.NO_RECENT_DATA,
            DataQuality.WATCH_SILENT, DataQuality.BATTERY_RESTRICTED, DataQuality.BACKGROUND_BLOCKED};
    private static final int[] DQ_ROWS = {
            R.string.dq_row_hc, R.string.dq_row_steps, R.string.dq_row_recent,
            R.string.dq_row_watch, R.string.dq_row_battery, R.string.dq_row_background};
    private static final int[] DQ_TITLES = {
            R.string.dq_hc_title, R.string.dq_perm_title, R.string.dq_nodata_title,
            R.string.dq_watch_title, R.string.dq_battery_title, R.string.dq_bg_title};

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        backgroundLauncher = registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(),
                result -> runDataCheck());
        writeLauncher = registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(),
                result -> runDebug(ctx -> {
                    String msg = DemoSeeder.seed(ctx);
                    SyncCoordinator.get().run(ctx, true);
                    return msg;
                }));
    }

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentPrivacyBinding.inflate(inflater, container, false);
        dataItems.clear();
        rows.clear();
        for (HealthAccessFragment.AccessItem item : HealthAccessFragment.ITEMS) {
            if (item.labelRes == R.string.access_item_background) continue;   // not a data type
            dataItems.add(item);
            ItemAccessRowBinding row = ItemAccessRowBinding.inflate(inflater, binding.dataSharedList, true);
            row.accessRowName.setText(item.labelRes);
            rows.add(row);
        }
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        vm = new ViewModelProvider(this).get(PrivacyViewModel.class);
        TextView[] nums = {binding.dataEndNum1, binding.dataEndNum2, binding.dataEndNum3, binding.dataEndNum4};
        for (int i = 0; i < nums.length; i++) nums[i].setText(String.format(Locale.getDefault(), "%d.", i + 1));

        binding.dataManage.setOnClickListener(v -> HealthAccessFragment.openHealthConnect(this));
        binding.dataStop.setOnClickListener(v -> confirmStop());
        setUpDataCheck(inflaterFor());
        setUpSettings();
        setUpDebugTools();
        vm.state().observe(getViewLifecycleOwner(), this::render);
    }

    private LayoutInflater inflaterFor() { return getLayoutInflater(); }

    private void setUpDataCheck(LayoutInflater inflater) {
        dqRows.clear();
        binding.dqList.removeAllViews();
        for (int i = 0; i < DQ_CODES.length; i++) {
            ItemAccessRowBinding row = ItemAccessRowBinding.inflate(inflater, binding.dqList, true);
            row.accessRowName.setText(DQ_ROWS[i]);
            final String code = DQ_CODES[i];
            row.getRoot().setOnClickListener(v -> {
                if (!dqCodes.contains(code)) return;
                try {
                    TodayFragment.runFix(this, code, dqWatchPackage, backgroundLauncher);
                } catch (ActivityNotFoundException | SecurityException e) {
                    HealthAccessFragment.openHealthConnect(this);
                }
            });
            dqRows.add(row);
        }
    }

    private void runDataCheck() {
        Context app = requireContext().getApplicationContext();
        CareLoopApp.io(() -> {
            DataQualityProbe probe = new DataQualityProbe(app);
            List<String> codes = probe.run(app);
            String pkg = probe.lastWatchPackage();
            CareLoopApp.main(() -> {
                if (!isAdded() || binding == null) return;
                dqCodes = codes;
                dqWatchPackage = pkg;
                int ok = MaterialColors.getColor(binding.getRoot(), com.google.android.material.R.attr.colorPrimary);
                int bad = MaterialColors.getColor(binding.getRoot(), com.google.android.material.R.attr.colorTertiary);
                for (int i = 0; i < dqRows.size(); i++) {
                    boolean problem = codes.contains(DQ_CODES[i]);
                    ItemAccessRowBinding row = dqRows.get(i);
                    row.accessRowStatus.setText(problem ? DQ_TITLES[i] : R.string.dq_ok);
                    row.accessRowStatus.setTextColor(problem ? bad : ok);
                    row.getRoot().setClickable(problem);
                }
            });
        });
    }

    private void setUpSettings() {
        Prefs prefs = Prefs.get(requireContext());
        binding.settingsUnits.check(Prefs.UNIT_KG.equals(prefs.getWeightUnit()) ? R.id.settings_units_kg : R.id.settings_units_lb);
        binding.settingsUnits.addOnButtonCheckedListener((g, id, checked) -> {
            if (checked) prefs.setWeightUnit(id == R.id.settings_units_kg ? Prefs.UNIT_KG : Prefs.UNIT_LB);
        });
        boolean available = SpeechRecognizer.isOnDeviceRecognitionAvailable(requireContext());
        binding.settingsVoice.setChecked(available && prefs.isVoiceEnabled());
        binding.settingsVoice.setEnabled(available);
        binding.settingsVoiceHelper.setVisibility(available ? View.GONE : View.VISIBLE);
        binding.settingsVoice.setOnCheckedChangeListener((b, checked) -> prefs.setVoiceEnabled(checked));
        binding.settingsReminderTimes.setOnClickListener(v -> ReminderTimesDialog.show(this, null));
    }

    @Override
    public void onResume() {
        super.onResume();
        runDataCheck();
        PrivacyViewModel.PrivacyState s = vm.state().getValue();
        if (s != null) render(s);
    }

    /** Debug builds only: DemoSeeder writes and removes synthetic readings in Health Connect. */
    private void setUpDebugTools() {
        if (!DemoSeeder.isAvailable() || !BuildConfig.DEBUG) {
            binding.debugCard.setVisibility(View.GONE);
            return;
        }
        binding.debugCard.setVisibility(View.VISIBLE);
        binding.debugSeed.setOnClickListener(v -> writeLauncher.launch(DemoSeeder.writePermissions()));
        binding.debugRemove.setOnClickListener(v -> runDebug(ctx -> {
            String msg = DemoSeeder.remove(ctx);
            SyncCoordinator.get().run(ctx, true);
            return msg;
        }));
        binding.debugSync.setOnClickListener(v -> runDebug(ctx -> {
            SyncCoordinator.SyncResult r = SyncCoordinator.get().run(ctx, true);
            return "Rebuilt " + r.daysRebuilt + " days, " + r.newFindings + " new findings";
        }));
        binding.debugEndWindow.setOnClickListener(v -> new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.debug_end_window)
                .setMessage(R.string.data_stop_confirm_body)
                .setPositiveButton(R.string.debug_end_window, (d, w) -> shredAndEnd(Config.REASON_WINDOW_ENDED))
                .setNegativeButton(R.string.cancel, null)
                .show());
    }

    private interface DebugTask { String run(Context ctx); }

    private void runDebug(DebugTask task) {
        if (binding == null) return;
        binding.debugStatus.setText("");
        Context ctx = requireContext().getApplicationContext();
        CareLoopApp.io(() -> {
            String msg = task.run(ctx);
            CareLoopApp.main(() -> {
                if (!isAdded() || binding == null) return;
                binding.debugStatus.setText(getString(R.string.debug_done, msg));
            });
        });
    }

    private void render(PrivacyViewModel.PrivacyState s) {
        if (!isAdded() || binding == null || s == null) return;
        Context ctx = requireContext();
        binding.dataWindowText.setText(s.windowText);
        binding.dataSharedTitle.setText(s.sharedTitle);
        binding.dataEndTitle.setText(s.endTitle);
        int allowedColor = MaterialColors.getColor(binding.getRoot(), com.google.android.material.R.attr.colorPrimary);
        int deniedColor = MaterialColors.getColor(binding.getRoot(), com.google.android.material.R.attr.colorOnSurfaceVariant);
        for (int i = 0; i < dataItems.size(); i++) {
            boolean ok = dataItems.get(i).granted(ctx);
            ItemAccessRowBinding row = rows.get(i);
            row.accessRowStatus.setText(ok ? s.untilText : getString(R.string.access_not_allowed));
            row.accessRowStatus.setTextColor(ok ? allowedColor : deniedColor);
        }
        if (s.sourcesText == null) {
            binding.dataSources.setVisibility(View.GONE);
        } else {
            binding.dataSources.setText(s.sourcesText);
            binding.dataSources.setVisibility(View.VISIBLE);
        }
    }

    private void confirmStop() {
        PrivacyViewModel.PrivacyState s = vm.state().getValue();
        String team = s == null ? "" : s.careTeamName;
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(getString(R.string.data_stop_confirm_title, team))
                .setMessage(R.string.data_stop_confirm_body)
                .setPositiveButton(R.string.data_stop_confirm_ok, (d, w) -> shredAndEnd(Config.REASON_STOPPED))
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void shredAndEnd(String reason) {
        Context ctx = requireContext().getApplicationContext();
        CareLoopApp.io(() -> {
            VaultShredder.shred(ctx, reason);
            CareLoopApp.main(this::goEnded);
        });
    }

    private void goEnded() {
        if (!isAdded()) return;
        NavController nav = NavHostFragment.findNavController(this);
        if (nav.getCurrentDestination() != null && nav.getCurrentDestination().getId() != R.id.windowEndedFragment) {
            nav.navigate(R.id.action_global_window_ended);
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        rows.clear();
        dqRows.clear();
        binding = null;
    }
}
