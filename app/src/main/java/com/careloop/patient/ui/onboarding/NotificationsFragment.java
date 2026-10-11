package com.careloop.patient.ui.onboarding;

import android.Manifest;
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

import com.careloop.patient.CareLoopApp;
import com.careloop.patient.Prefs;
import com.careloop.patient.R;
import com.careloop.patient.databinding.FragmentNotificationsBinding;
import com.careloop.patient.reminders.ReminderScheduler;
import com.careloop.patient.sync.SyncCoordinator;
import com.careloop.patient.sync.WorkScheduler;
import com.careloop.patient.widget.WidgetUpdater;

public class NotificationsFragment extends Fragment {
    private FragmentNotificationsBinding binding;
    private ActivityResultLauncher<String> launcher;
    private boolean finished;

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        launcher = registerForActivityResult(new ActivityResultContracts.RequestPermission(),
                granted -> finishOnboarding());
    }

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentNotificationsBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        binding.notifAllow.setOnClickListener(v -> launcher.launch(Manifest.permission.POST_NOTIFICATIONS));
        binding.notifSkip.setOnClickListener(v -> finishOnboarding());
    }

    private void finishOnboarding() {
        if (!isAdded() || binding == null || finished) return;
        finished = true;
        Context ctx = requireContext().getApplicationContext();
        Prefs.get(ctx).setOnboardingDone(true);
        WorkScheduler.scheduleAll(ctx);
        CareLoopApp.io(() -> {
            SyncCoordinator.get().run(ctx, true);
            ReminderScheduler.scheduleNext48h(ctx);
            WidgetUpdater.updateAll(ctx);
        });
        NavHostFragment.findNavController(this).navigate(R.id.action_notifications_to_today);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
