package com.careloop.patient.ui.checkin;

import android.content.Context;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.FragmentActivity;
import androidx.fragment.app.FragmentManager;
import androidx.navigation.Navigation;

import com.careloop.patient.CareLoopApp;
import com.careloop.patient.R;
import com.careloop.patient.checkin.QuickCheckIns;
import com.careloop.patient.core.pack.QuickCheckIn;
import com.careloop.patient.core.pack.SafetyRule;
import com.careloop.patient.data.LocalStore;
import com.careloop.patient.databinding.ViewQuickCheckinBinding;
import com.careloop.patient.notify.Notifications;
import com.careloop.patient.ui.help.HelpFragment;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;

import java.time.Instant;
import java.util.List;

/** The movement check-in over the screen that is open: after a dose is logged, or from a movement prompt. */
public class QuickCheckInSheet extends BottomSheetDialogFragment {
    private static final String TAG = "quick_checkin";
    private static final String ARG_HOUR = "hour_ms", ARG_TRIGGER = "trigger", ARG_MOVE = "move";
    /** After a tap, how long the thank-you stays before the sheet closes. */
    private static final long DONE_MS = 1600L;

    private ViewQuickCheckinBinding binding;
    private Context app;

    /**
     * Shows it unless this hour is answered, the plan has no movement check-in, or one is showing already.
     * {@code move}: the first answer given on the notification (-1 or 1), or null. Call from the main thread.
     */
    public static void offer(FragmentActivity activity, Instant hour, String trigger, Integer move) {
        Context app = activity.getApplicationContext();
        CareLoopApp.db(() -> {
            QuickCheckIn quick = QuickCheckIns.of(LocalStore.get(app).carePlan());
            if (quick == null || QuickCheckIns.answered(app, hour)) return;
            CareLoopApp.main(() -> {
                FragmentManager fm = activity.getSupportFragmentManager();
                if (activity.isFinishing() || fm.isStateSaved() || fm.findFragmentByTag(TAG) != null) return;
                Bundle args = new Bundle();
                args.putLong(ARG_HOUR, hour.toEpochMilli());
                args.putString(ARG_TRIGGER, trigger);
                if (move != null) args.putInt(ARG_MOVE, move);
                QuickCheckInSheet sheet = new QuickCheckInSheet();
                sheet.setArguments(args);
                sheet.show(fm, TAG);
            });
        });
    }

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = ViewQuickCheckinBinding.inflate(inflater, container, false);
        int pad = getResources().getDimensionPixelSize(R.dimen.card_padding);
        binding.getRoot().setPadding(pad, pad / 2, pad, pad);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        Bundle a = requireArguments();
        Instant hour = Instant.ofEpochMilli(a.getLong(ARG_HOUR));
        String trigger = a.getString(ARG_TRIGGER);
        Integer move = a.containsKey(ARG_MOVE) ? a.getInt(ARG_MOVE) : null;
        app = requireContext().getApplicationContext();
        Notifications.cancel(app, com.careloop.patient.Config.NOTIF_QUICK);   // answered here, not there
        CareLoopApp.db(() -> {
            QuickCheckIn quick = QuickCheckIns.of(LocalStore.get(app).carePlan());
            CareLoopApp.main(() -> {
                if (binding == null) return;
                if (quick == null) {
                    dismissAllowingStateLoss();
                    return;
                }
                // A rotation starts the questions again: health answers are not kept in the saved state.
                new QuickCheckInPanel(binding, quick, hour, trigger, this::sent).start(move);
            });
        });
    }

    private void sent(List<SafetyRule> hits) {
        FragmentActivity activity = getActivity();
        if (!hits.isEmpty()) {
            dismissAllowingStateLoss();
            if (activity == null || activity.isFinishing() || activity.getSupportFragmentManager().isStateSaved()) {
                Notifications.showHelp(app, hits.get(0));
            } else {
                Navigation.findNavController(activity, R.id.nav_host).navigate(R.id.helpFragment, HelpFragment.args(hits.get(0).id));
            }
            return;
        }
        if (binding != null) binding.getRoot().postDelayed(() -> {
            if (isAdded()) dismissAllowingStateLoss();
        }, DONE_MS);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
