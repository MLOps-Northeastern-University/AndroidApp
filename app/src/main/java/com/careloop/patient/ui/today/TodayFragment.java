package com.careloop.patient.ui.today;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.fragment.NavHostFragment;
import androidx.work.WorkInfo;
import androidx.work.WorkManager;

import com.careloop.patient.CareLoopApp;
import com.careloop.patient.Config;
import com.careloop.patient.R;
import com.careloop.patient.core.plan.CarePlan;
import com.careloop.patient.core.plan.Monitoring;
import com.careloop.patient.core.reading.DataCheck;
import com.careloop.patient.data.LocalStore;
import com.careloop.patient.databinding.FragmentTodayBinding;
import com.careloop.patient.databinding.ItemDoseBinding;
import com.careloop.patient.databinding.ItemMessageBinding;
import com.careloop.patient.ui.messages.MessagesFragment;
import com.careloop.patient.ui.meds.DoseRows;
import com.careloop.patient.sync.WorkScheduler;
import com.careloop.patient.ui.Format;
import com.careloop.patient.ui.Links;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

public class TodayFragment extends Fragment {
    private FragmentTodayBinding binding;
    private TodayViewModel vm;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentTodayBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        vm = new ViewModelProvider(this).get(TodayViewModel.class);
        binding.todayRefresh.setOnRefreshListener(this::syncNow);
        binding.todaySyncNow.setOnClickListener(v -> syncNow());
        binding.checkFix.setOnClickListener(v -> Links.openHealthConnect(this));
        binding.checkinNow.setOnClickListener(v -> NavHostFragment.findNavController(this).navigate(R.id.checkInFragment));
        binding.addReading.setOnClickListener(v -> NavHostFragment.findNavController(this).navigate(R.id.manualReadingFragment));
        binding.todayMessagesAll.setOnClickListener(v -> NavHostFragment.findNavController(this).navigate(R.id.messagesFragment));
        binding.todayMedsAll.setOnClickListener(v -> NavHostFragment.findNavController(this).navigate(R.id.medicinesFragment));
        binding.todayMedsChanged.medsChangedOpen.setOnClickListener(v ->
                NavHostFragment.findNavController(this).navigate(R.id.medicinesChangedFragment));
        vm.state().observe(getViewLifecycleOwner(), this::render);
        CareLoopApp.CHANGED.observe(getViewLifecycleOwner(), t -> vm.load());
        WorkManager.getInstance(requireContext()).getWorkInfosForUniqueWorkLiveData(Config.WORK_SYNC_NOW)
                .observe(getViewLifecycleOwner(), this::renderSyncing);
    }

    @Override
    public void onResume() {
        super.onResume();
        vm.load();
    }

    private void syncNow() {
        WorkScheduler.syncNow(requireContext(), WorkScheduler.REASON_MANUAL, false, false);
    }

    private void renderSyncing(List<WorkInfo> infos) {
        if (binding == null) return;
        boolean running = false;
        for (WorkInfo w : infos) if (w.getState() == WorkInfo.State.RUNNING) running = true;
        binding.todayRefresh.setRefreshing(running);
        binding.todaySyncNow.setEnabled(!running);
        binding.todaySyncNow.setText(running ? R.string.today_syncing : R.string.today_sync_now);
    }

    private void render(TodayViewModel.State s) {
        if (binding == null || s == null || s.plan == null) return;
        CarePlan plan = s.plan;
        int hour = LocalTime.now().getHour();
        int hello = hour >= 5 && hour < 12 ? R.string.today_morning
                : hour >= 12 && hour < 18 ? R.string.today_afternoon : R.string.today_evening;
        binding.todayHello.setText(getString(hello, plan.patient.displayName()));

        StringBuilder synced = new StringBuilder();
        if (s.lastSyncMs == 0) synced.append(getString(R.string.today_synced_never));
        else synced.append(getString(R.string.today_synced, Format.ago(requireContext(), s.lastSyncMs)));
        if (s.waiting > 0) synced.append(" · ").append(getResources().getQuantityString(R.plurals.today_waiting, s.waiting, s.waiting));
        if (!s.lastSyncOk) synced.append('\n').append(getString(R.string.today_synced_failed));
        binding.todaySynced.setText(synced);

        renderWindow(plan);
        renderMedicines(s);
        renderCheckIn(s);
        binding.todayMessages.setVisibility(s.messages.isEmpty() ? View.GONE : View.VISIBLE);
        binding.todayMessagesList.removeAllViews();
        for (LocalStore.MessageEntry e : s.messages) {
            MessagesFragment.bind(this, ItemMessageBinding.inflate(getLayoutInflater(), binding.todayMessagesList, true), e);
        }
        renderCheck(s.problems);
    }

    private void renderWindow(CarePlan plan) {
        Monitoring m = plan.monitoring;
        LocalDate today = LocalDate.now();
        int length = m.lengthDays();
        if (m.state(today) == Monitoring.STATE_NOT_STARTED) {
            binding.windowDay.setText(getString(R.string.window_not_started, Format.shortDate(m.startDate)));
            binding.windowOf.setText(null);
            binding.windowLeft.setText(null);
            binding.windowTicks.setWindow(length, 0);
        } else {
            int day = m.dayNumber(today);
            int left = m.daysLeft(today);
            binding.windowDay.setText(getString(R.string.window_day, day));
            binding.windowOf.setText(getString(R.string.window_of, length));
            binding.windowLeft.setText(left <= 0 ? getString(R.string.window_last_day) : getResources().getQuantityString(R.plurals.window_left, left, left));
            binding.windowTicks.setWindow(length, day);
        }
        binding.windowWith.setText(getString(R.string.window_with, plan.careTeam.doctor, Format.shortDate(m.endDate)));
    }

    /** Pending doses first (the next three), or "All done" once every dose today is marked. */
    private void renderMedicines(TodayViewModel.State s) {
        binding.todayMedsChanged.getRoot().setVisibility(s.medicinesChanged ? View.VISIBLE : View.GONE);
        binding.todayMedsCard.setVisibility(s.dosesToday.isEmpty() ? View.GONE : View.VISIBLE);
        binding.todayMedsList.removeAllViews();
        int shown = 0;
        for (LocalStore.DoseEntry e : s.dosesToday) {
            if (!e.isPending() || shown == 3) continue;
            ItemDoseBinding row = ItemDoseBinding.inflate(getLayoutInflater(), binding.todayMedsList, true);
            DoseRows.bind(row, e, s.plan.prescription.medicine(e.dose.medicineId));
            shown++;
        }
        if (shown == 0 && !s.dosesToday.isEmpty()) {
            TextView done = new TextView(requireContext());
            done.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyLarge);
            done.setText(R.string.today_meds_done);
            done.setPadding(0, 16, 0, 0);
            binding.todayMedsList.addView(done);
        }
    }

    private void renderCheckIn(TodayViewModel.State s) {
        boolean hasQuestions = !s.plan.questions().isEmpty();
        if (s.checkInAsked) binding.checkinText.setText(R.string.today_checkin_asked);
        else if (s.checkInDone) binding.checkinText.setText(R.string.today_checkin_done);
        else if (s.checkInTime != null) binding.checkinText.setText(getString(R.string.today_checkin_at, Format.time(s.checkInTime)));
        else binding.checkinText.setText(R.string.today_checkin_any);
        binding.checkinNow.setVisibility(hasQuestions && !s.checkInDone ? View.VISIBLE : View.GONE);
    }

    private void renderCheck(List<DataCheck.Problem> problems) {
        if (problems.isEmpty()) {
            binding.checkText.setText(R.string.check_ok);
            binding.checkFix.setVisibility(View.GONE);
            return;
        }
        StringBuilder sb = new StringBuilder();
        boolean fixable = false;
        for (DataCheck.Problem p : problems) {
            if (sb.length() > 0) sb.append("\n\n");
            switch (p.code) {
                case DataCheck.HC_UNAVAILABLE: sb.append(getString(R.string.check_hc_unavailable)); break;
                case DataCheck.PERMISSION_OFF:
                    sb.append(getString(R.string.check_permission_off, Format.metric(requireContext(), p.metric)));
                    fixable = true;
                    break;
                case DataCheck.BACKGROUND_OFF: sb.append(getString(R.string.check_background_off)); fixable = true; break;
                case DataCheck.BATTERY_RESTRICTED: sb.append(getString(R.string.check_battery)); break;
                case DataCheck.WATCH_SILENT: sb.append(getString(R.string.check_watch_silent)); break;
                default: break;
            }
        }
        binding.checkText.setText(sb);
        binding.checkFix.setVisibility(fixable ? View.VISIBLE : View.GONE);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
