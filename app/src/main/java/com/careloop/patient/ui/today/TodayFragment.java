package com.careloop.patient.ui.today;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.NavController;
import androidx.navigation.fragment.NavHostFragment;

import com.google.android.material.color.MaterialColors;
import com.careloop.patient.Config;
import com.careloop.patient.CareLoopApp;
import com.careloop.patient.Prefs;
import com.careloop.patient.R;
import com.careloop.patient.core.DataQuality;
import com.careloop.patient.databinding.FragmentTodayBinding;
import com.careloop.patient.databinding.ItemVitalBinding;
import com.careloop.patient.health.DataQualityProbe;
import com.careloop.patient.health.HealthPerms;
import com.careloop.patient.sync.SyncCoordinator;
import com.careloop.patient.ui.care.CareFragment;
import com.careloop.patient.ui.onboarding.HealthAccessFragment;
import com.careloop.patient.ui.vitals.ManualVitalSheet;

import java.util.List;

public class TodayFragment extends Fragment {
    private FragmentTodayBinding binding;
    private TodayViewModel vm;
    private ActivityResultLauncher<String[]> backgroundLauncher;
    private ActivityResultLauncher<String[]> vitalsLauncher;
    private boolean syncing;

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        backgroundLauncher = registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(),
                result -> runSync());
        vitalsLauncher = registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(),
                result -> runSync());
    }

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentTodayBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        vm = new ViewModelProvider(this).get(TodayViewModel.class);
        binding.todayRefresh.setColorSchemeColors(
                MaterialColors.getColor(view, com.google.android.material.R.attr.colorPrimary));
        binding.todayRefresh.setOnRefreshListener(this::runSync);
        binding.checkinStart.setOnClickListener(v ->
                NavHostFragment.findNavController(this).navigate(R.id.action_today_to_check_in));
        binding.dataCheckFix.setOnClickListener(v -> runDataCheckFix());
        binding.medsTodayOpen.setOnClickListener(v -> NavHostFragment.findNavController(this).navigate(R.id.careFragment));
        binding.vitals2Add.setOnClickListener(v -> new ManualVitalSheet().show(getChildFragmentManager(), "manual_vital"));
        binding.vitals2Connect.setOnClickListener(v ->
                vitalsLauncher.launch(new String[] {HealthPerms.READ_WEIGHT, HealthPerms.READ_BLOOD_PRESSURE}));
        binding.nextVisitCalendar.setOnClickListener(v -> {
            TodayViewModel.TodayState st = vm.state().getValue();
            if (st != null && st.nextVisit != null) CareFragment.addToCalendar(this, st.nextVisit);
        });
        binding.vitalWeight.vitalName.setText(R.string.vital_weight);
        binding.vitalBp.vitalName.setText(R.string.vital_bp);
        Drawable check = AppCompatResources.getDrawable(requireContext(), R.drawable.ic_check_circle);
        if (check != null) {
            check = check.mutate();
            int size = Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 18, getResources().getDisplayMetrics()));
            check.setBounds(0, 0, size, size);
            check.setTint(MaterialColors.getColor(view, com.google.android.material.R.attr.colorPrimary));
            binding.todayReviewed.setCompoundDrawablesRelative(check, null, null, null);
        }

        binding.vitalRhr.vitalName.setText(R.string.vital_rhr);
        binding.vitalRr.vitalName.setText(R.string.vital_rr);
        binding.vitalSpo2.vitalName.setText(R.string.vital_spo2);
        binding.vitalSleep.vitalName.setText(R.string.vital_sleep);

        vm.state().observe(getViewLifecycleOwner(), this::render);
    }

    @Override
    public void onResume() {
        super.onResume();
        vm.bump();
        runDataCheck();
        Prefs p = Prefs.get(requireContext());
        if (!p.isShredDone()
                && System.currentTimeMillis() - p.getLastSyncMs() > Config.FOREGROUND_SYNC_MIN_INTERVAL_MS) {
            runSync();
        }
    }

    private void runDataCheck() {
        Context ctx = requireContext().getApplicationContext();
        CareLoopApp.io(() -> {
            DataQualityProbe probe = new DataQualityProbe(ctx);
            List<String> codes = probe.run(ctx);
            TodayViewModel.DataCheck dc = new TodayViewModel.DataCheck(codes, probe.lastWatchSourceName(),
                    probe.lastWatchRecord(), probe.lastWatchPackage());
            CareLoopApp.main(() -> {
                if (!isAdded() || binding == null) return;
                vm.setDataCheck(dc);
            });
        });
    }

    /** Same fixes as the Data check list on Your data. */
    public static void runFix(Fragment f, String code, String watchPackage, ActivityResultLauncher<String[]> backgroundLauncher) {
        Context ctx = f.requireContext();
        if (DataQuality.NO_STEPS_PERMISSION.equals(code)) {
            HealthAccessFragment.openHealthConnect(f);
        } else if (DataQuality.WATCH_SILENT.equals(code)) {
            Intent launch = watchPackage == null ? null : ctx.getPackageManager().getLaunchIntentForPackage(watchPackage);
            if (launch != null) f.startActivity(launch);
        } else if (DataQuality.BATTERY_RESTRICTED.equals(code)) {
            f.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + ctx.getPackageName())));
        } else if (DataQuality.BACKGROUND_BLOCKED.equals(code)) {
            backgroundLauncher.launch(new String[] {HealthPerms.READ_IN_BACKGROUND});
        } else if (DataQuality.NO_RECENT_DATA.equals(code)) {
            HealthAccessFragment.openHealthConnectHome(f);
        }
    }

    private void runDataCheckFix() {
        TodayViewModel.TodayState st = vm.state().getValue();
        if (st == null || st.dataCheckCode == null) return;
        try {
            runFix(this, st.dataCheckCode, st.watchPackage, backgroundLauncher);
        } catch (ActivityNotFoundException | SecurityException e) {
            HealthAccessFragment.openHealthConnect(this);
        }
    }

    private void runSync() {
        if (!isAdded() || binding == null || syncing) return;
        syncing = true;
        binding.todayRefresh.setRefreshing(true);
        Context ctx = requireContext().getApplicationContext();
        CareLoopApp.io(() -> {
            SyncCoordinator.SyncResult r = SyncCoordinator.get().run(ctx, true);
            CareLoopApp.main(() -> {
                syncing = false;
                if (!isAdded() || binding == null) return;
                binding.todayRefresh.setRefreshing(false);
                if (r.shredded) {
                    NavController nav = NavHostFragment.findNavController(this);
                    if (nav.getCurrentDestination() != null
                            && nav.getCurrentDestination().getId() != R.id.windowEndedFragment) {
                        nav.navigate(R.id.action_global_window_ended);
                    }
                    return;
                }
                vm.bump();
            });
        });
    }

    private void render(TodayViewModel.TodayState s) {
        if (!isAdded() || binding == null || s == null) return;
        binding.todayHello.setText(s.hello);
        binding.todaySynced.setText(s.syncedText);

        binding.windowDay.setText(s.dayText);
        binding.windowLeft.setText(s.daysLeftText);
        binding.windowOf.setText(s.windowOf);
        binding.windowTicks.setWindow(s.lengthDays, s.dayNumber);
        binding.windowTicks.setContentDescription(s.ticksCd);
        binding.windowStartDate.setText(s.startDate);
        binding.windowEndDate.setText(s.endDate);
        binding.windowNote.setText(s.windowNote);

        binding.checkinCard.setVisibility(s.checkInVisible ? View.VISIBLE : View.GONE);
        binding.checkinCardBody.setText(s.checkInBodyRes);
        binding.todayReviewed.setVisibility(s.reviewedText == null ? View.GONE : View.VISIBLE);
        binding.todayReviewed.setText(s.reviewedText);

        boolean dq = s.dataCheckCode != null;
        binding.dataCheckCard.setVisibility(dq ? View.VISIBLE : View.GONE);
        if (dq) {
            binding.dataCheckTitle.setText(s.dataCheckTitle);
            binding.dataCheckBody.setText(s.dataCheckBody);
            binding.dataCheckFix.setVisibility(s.dataCheckFix == null ? View.GONE : View.VISIBLE);
            binding.dataCheckFix.setText(s.dataCheckFix);
        }

        binding.medsTodayCard.setVisibility(s.medsVisible ? View.VISIBLE : View.GONE);
        if (s.medsVisible) {
            binding.medsTodayBody.setText(s.medsBody);
            binding.medsTodayProgress.setMax(Math.max(1, s.medsDue));
            binding.medsTodayProgress.setProgressCompat(s.medsTaken, false);
        }

        binding.vitals2Card.setVisibility(s.vitals2Visible ? View.VISIBLE : View.GONE);
        if (s.vitals2Visible) {
            binding.vitalWeight.getRoot().setVisibility(s.showWeight ? View.VISIBLE : View.GONE);
            binding.vitalBp.getRoot().setVisibility(s.showBp ? View.VISIBLE : View.GONE);
            binding.vitals2Divider.setVisibility(s.showWeight && s.showBp ? View.VISIBLE : View.GONE);
            if (s.showWeight) bindVital(binding.vitalWeight, s.weight);
            if (s.showBp) bindVital(binding.vitalBp, s.bp);
            Context ctx = requireContext();
            boolean missing = ctx.checkSelfPermission(HealthPerms.READ_WEIGHT) != PackageManager.PERMISSION_GRANTED
                    || ctx.checkSelfPermission(HealthPerms.READ_BLOOD_PRESSURE) != PackageManager.PERMISSION_GRANTED;
            binding.vitals2Connect.setVisibility(missing ? View.VISIBLE : View.GONE);
        }

        binding.nextVisitCard.setVisibility(s.nextVisit == null ? View.GONE : View.VISIBLE);
        if (s.nextVisit != null) {
            binding.nextVisitTitle.setText(s.nextVisit.title);
            binding.nextVisitWhen.setText(s.nextVisitWhen);
        }

        binding.walkGoal.setText(s.goalText);
        binding.walkSteps.setText(s.stepsText);
        binding.walkProgress.setProgressCompat(s.progress, false);
        binding.walkNudge.setText(s.nudge);

        bindVital(binding.vitalRhr, s.rhr);
        bindVital(binding.vitalRr, s.rr);
        bindVital(binding.vitalSpo2, s.spo2);
        bindVital(binding.vitalSleep, s.sleep);

    }

    private void bindVital(ItemVitalBinding row, TodayViewModel.VitalRow v) {
        row.vitalValue.setText(v.value);
        row.vitalUnit.setText(v.unit);
        row.vitalUnit.setVisibility(v.unit == null || v.unit.isEmpty() ? View.GONE : View.VISIBLE);
        row.vitalNote.setText(v.note);
        row.vitalNote.setVisibility(v.note == null || v.note.isEmpty() ? View.GONE : View.VISIBLE);
        int color = MaterialColors.getColor(row.getRoot(), v.warn
                ? com.google.android.material.R.attr.colorTertiary
                : com.google.android.material.R.attr.colorOnSurfaceVariant);
        row.vitalNote.setTextColor(color);
        row.vitalSpark.setData(v.spark, v.warn);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
