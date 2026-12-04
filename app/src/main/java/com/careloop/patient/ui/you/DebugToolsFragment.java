package com.careloop.patient.ui.you;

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

import com.google.android.material.button.MaterialButton;
import com.google.android.material.snackbar.Snackbar;
import com.careloop.patient.CareLoopApp;
import com.careloop.patient.Prefs;
import com.careloop.patient.R;
import com.careloop.patient.core.sync.Outbox;
import com.careloop.patient.data.LocalStore;
import com.careloop.patient.data.ModelRow;
import com.careloop.patient.databinding.FragmentDebugToolsBinding;
import com.careloop.patient.debugtools.DemoSeeder;
import com.careloop.patient.debugtools.PhoneWatch;
import com.careloop.patient.debugtools.SyntheticWatch;
import com.careloop.patient.model.ModelManager;
import com.careloop.patient.net.ApiProvider;
import com.careloop.patient.net.FakeServer;
import com.careloop.patient.sync.SyncEngine;
import com.careloop.patient.sync.WorkScheduler;
import com.careloop.patient.ui.Format;

import java.util.Map;

/** Debug builds only: demo readings, care team actions on the demo server, and network switches. */
public class DebugToolsFragment extends Fragment {
    private FragmentDebugToolsBinding binding;
    private boolean syncingSwitch;
    private ActivityResultLauncher<String[]> writeLauncher;
    private ActivityResultLauncher<String[]> removeLauncher;

    private static final Object[][] SIMS = {
            {FakeServer.SIM_PRESCRIPTION, R.string.debug_sim_prescription},
            {FakeServer.SIM_APPOINTMENT, R.string.debug_sim_appointment},
            {FakeServer.SIM_MESSAGE, R.string.debug_sim_message},
            {FakeServer.SIM_CHECKIN, R.string.debug_sim_checkin},
            {FakeServer.SIM_LAB, R.string.debug_sim_lab},
            {FakeServer.SIM_MODEL_NEW, R.string.debug_sim_model_new},
            {FakeServer.SIM_MODEL_ROLLBACK, R.string.debug_sim_model_rollback},
            {FakeServer.SIM_MODEL_BAD, R.string.debug_sim_model_bad},
            {FakeServer.SIM_END, R.string.debug_sim_end},
    };

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        writeLauncher = registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), r -> seed());
        // Health Connect deletes an app's own records only while it still has write access to that type.
        removeLauncher = registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), r -> {
            Context app = requireContext().getApplicationContext();
            CareLoopApp.io(() -> say(DemoSeeder.remove(app)));
        });
    }

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentDebugToolsBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        Context app = requireContext().getApplicationContext();
        binding.debugSeed.setOnClickListener(v -> writeLauncher.launch(DemoSeeder.writePermissions()));
        binding.debugUnseed.setOnClickListener(v -> removeLauncher.launch(DemoSeeder.writePermissions()));
        binding.debugWatchSynthetic.setEnabled(SyntheticWatch.isAvailable());
        binding.debugWatchSynthetic.setOnClickListener(v -> watch(binding.debugWatchSynthetic, () -> SyntheticWatch.run(app)));
        // Staging has only the phone's own tools: hide the cards of tools this build doesn't have, and their chips.
        boolean seeder = DemoSeeder.isAvailable();
        binding.debugCardHc.setVisibility(seeder ? View.VISIBLE : View.GONE);
        binding.debugJumpHc.setVisibility(seeder ? View.VISIBLE : View.GONE);
        binding.debugWatchSynthetic.setVisibility(SyntheticWatch.isAvailable() ? View.VISIBLE : View.GONE);
        boolean fakeServer = ApiProvider.fake(app) != null;
        binding.debugCardServer.setVisibility(fakeServer || seeder ? View.VISIBLE : View.GONE);
        binding.debugJumpServer.setVisibility(fakeServer || seeder ? View.VISIBLE : View.GONE);

        // Demo patients replayed live (debug and staging tools; release builds have no Demo tools at all).
        boolean demo = com.careloop.patient.debugtools.DemoMode.isAvailable();
        binding.debugCardDemo.setVisibility(demo ? View.VISIBLE : View.GONE);
        binding.debugJumpDemo.setVisibility(demo ? View.VISIBLE : View.GONE);
        com.careloop.patient.debugtools.DemoMode.presets(this, binding.debugDemoSlot);

        // The chips jump to their card.
        jump(binding.debugJumpDemo, binding.debugCardDemo);
        jump(binding.debugJumpPhone, binding.debugCardPhone);
        jump(binding.debugJumpReplay, binding.debugCardReplay);
        jump(binding.debugJumpSync, binding.debugCardSync);
        jump(binding.debugJumpHc, binding.debugCardHc);
        jump(binding.debugJumpServer, binding.debugCardServer);

        // The phone as the watch: on or off, Live (1-minute chunks), any hour, and running in the background.
        boolean phone = PhoneWatch.isAvailable(app);
        binding.debugPhoneWatch.setEnabled(phone);
        binding.debugPhoneLive.setEnabled(phone);
        binding.debugPhoneNow.setEnabled(phone);
        binding.debugPhoneAllow.setEnabled(phone);
        binding.debugPhoneWatch.setChecked(PhoneWatch.isOn(app));
        binding.debugPhoneLive.setChecked(PhoneWatch.isLive(app));
        binding.debugPhoneNow.setChecked(PhoneWatch.isRecordNow(app));
        binding.debugPhoneWatch.setOnCheckedChangeListener((b, on) -> {
            if (syncingSwitch) return;   // set from the state, not by a tap
            CareLoopApp.io(() -> {
                String problem = PhoneWatch.set(app, on);   // on: stops a demo patient replay (one watch at a time)
                if (problem != null) say(problem);
                phoneStatus();
            });
        });
        binding.debugPhoneLive.setOnCheckedChangeListener((b, on) -> CareLoopApp.io(() -> {
            String problem = PhoneWatch.setLive(app, on);
            if (problem != null) say(problem);
        }));
        binding.debugPhoneNow.setOnCheckedChangeListener((b, on) -> CareLoopApp.io(() -> {
            String problem = PhoneWatch.setRecordNow(app, on);
            if (problem != null) say(problem);
        }));
        binding.debugPhoneAllow.setOnClickListener(v -> PhoneWatch.askBackgroundAllowed(requireContext()));

        // Recorded COPS movement (Ayush's 2-hour replay).
        binding.debugCopsStream.setEnabled(phone);
        binding.debugCopsStream.setOnClickListener(v -> {
            v.setEnabled(false);
            binding.debugCopsStatus.setText("Reading the COPS data...");
            CareLoopApp.io(() -> {
                String done = com.careloop.patient.debugtools.CopsStream.run(app,
                        line -> CareLoopApp.main(() -> { if (binding != null) binding.debugCopsStatus.setText(line); }));
                CareLoopApp.main(() -> {
                    if (binding == null) return;
                    binding.debugCopsStatus.setText(done);
                    v.setEnabled(true);
                });
            });
        });
        binding.debugLocal.setOnClickListener(v -> CareLoopApp.io(() ->
                say(getString(R.string.debug_local_done, SyncEngine.runLocal(app)))));
        binding.debugSync.setOnClickListener(v -> WorkScheduler.syncNow(app, WorkScheduler.REASON_MANUAL, true, true));
        FakeServer fake = ApiProvider.fake(app);
        // The movement prompt now, whatever the hour, and today's random times (works with the real Backend too).
        MaterialButton prompt = new MaterialButton(requireContext(), null,
                com.google.android.material.R.attr.materialButtonOutlinedStyle);
        prompt.setText(R.string.debug_prompt_now);
        prompt.setOnClickListener(v -> CareLoopApp.io(() -> {
            com.careloop.patient.core.plan.CarePlan plan = com.careloop.patient.data.LocalStore.get(app).carePlan();
            if (com.careloop.patient.checkin.QuickCheckIns.of(plan) == null) {
                say(getString(R.string.debug_prompt_none));
                return;
            }
            com.careloop.patient.notify.Notifications.showQuickCheckIn(app,
                    com.careloop.patient.checkin.QuickCheckIns.hourNow(),
                    com.careloop.patient.core.pack.CheckInResponse.TRIGGER_PROMPT);
            StringBuilder times = new StringBuilder();
            for (java.time.LocalTime t : com.careloop.patient.checkin.QuickCheckIns.promptTimes(app, plan, java.time.LocalDate.now())) {
                if (times.length() > 0) times.append(", ");
                times.append(Format.time(t));
            }
            say(getString(R.string.debug_prompt_times, times));
        }));
        binding.debugSimList.addView(prompt, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        for (Object[] sim : SIMS) {
            MaterialButton b = new MaterialButton(requireContext(), null,
                    com.google.android.material.R.attr.materialButtonOutlinedStyle);
            b.setText((Integer) sim[1]);
            b.setEnabled(fake != null);
            b.setOnClickListener(v -> CareLoopApp.io(() -> {
                boolean ok = fake != null && fake.simulate((String) sim[0]);
                say(ok ? getString(R.string.debug_done, b.getText()) : getString(R.string.debug_not_fake));
            }));
            binding.debugSimList.addView(b, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        binding.debugServerNote.setText(fake != null ? R.string.debug_server_note_fake : R.string.debug_server_note_real);
        binding.debugOffline.setEnabled(fake != null);
        binding.debugErrors.setEnabled(fake != null);
        if (fake != null) {
            binding.debugOffline.setChecked(fake.isOffline());
            binding.debugErrors.setChecked(fake.hasServerErrors());
            binding.debugOffline.setOnCheckedChangeListener((c, on) -> fake.setOffline(on));
            binding.debugErrors.setOnCheckedChangeListener((c, on) -> fake.setServerErrors(on));
        }
        CareLoopApp.CHANGED.observe(getViewLifecycleOwner(), t -> {
            status();
            phoneStatus();
        });
    }

    @Override
    public void onResume() {
        super.onResume();
        status();
        phoneStatus();
    }

    /** Scrolls the page so the card is at the top. */
    private void jump(View chip, View card) {
        chip.setOnClickListener(v -> binding.debugScroll.smoothScrollTo(0, card.getTop()));
    }

    /** Whether the phone may run in the background, and what it has recorded so far. */
    private void phoneStatus() {
        Context app = requireContext().getApplicationContext();
        CareLoopApp.io(() -> {
            boolean allowed = PhoneWatch.isBackgroundAllowed(app);
            boolean phoneOn = PhoneWatch.isOn(app);   // a demo patient replay turns it off
            String sent = PhoneWatch.status(app);
            String paused = PhoneWatch.pausedReason(app);
            String line = !PhoneWatch.isOn(app)
                    ? (sent != null ? "Off. " + sent : "Off.")
                    : paused != null
                    ? paused + (sent != null ? "\n" + sent : "")
                    : (sent != null ? sent : "On. The first chunk is sent when it ends ("
                    + (PhoneWatch.isLive(app) ? "1 minute" : "10 minutes") + ").");
            CareLoopApp.main(() -> {
                if (binding == null) return;
                binding.debugPhoneBackground.setText(allowed ? R.string.debug_phone_allowed : R.string.debug_phone_not_allowed);
                binding.debugPhoneAllow.setVisibility(allowed ? View.GONE : View.VISIBLE);
                binding.debugPhoneStatus.setText(line);
                if (binding.debugPhoneWatch.isChecked() != phoneOn) {
                    syncingSwitch = true;
                    binding.debugPhoneWatch.setChecked(phoneOn);
                    syncingSwitch = false;
                }
            });
        });
    }

    private void seed() {
        Context app = requireContext().getApplicationContext();
        CareLoopApp.io(() -> {
            say(DemoSeeder.seed(app));
            WorkScheduler.syncNow(app, WorkScheduler.REASON_MANUAL, false, false);
        });
    }

    /** Runs a watch tool off the main thread with its button off, then syncs so the chunks go out. */
    private void watch(View button, java.util.function.Supplier<String> tool) {
        Context app = requireContext().getApplicationContext();
        button.setEnabled(false);
        CareLoopApp.io(() -> {
            say(tool.get());
            CareLoopApp.notifyChanged();
            WorkScheduler.syncNow(app, WorkScheduler.REASON_MANUAL, false, false);
            CareLoopApp.main(() -> {
                if (binding != null) button.setEnabled(true);
            });
        });
    }

    private void say(String s) {
        CareLoopApp.main(() -> {
            if (binding != null) Snackbar.make(binding.getRoot(), s, Snackbar.LENGTH_LONG).setTextMaxLines(5).show();
        });
    }

    /** Counts and ids only; no health values. */
    private void status() {
        Context app = requireContext().getApplicationContext();
        CareLoopApp.db(() -> {
            LocalStore store = LocalStore.get(app);
            StringBuilder sb = new StringBuilder();
            Prefs p = Prefs.get(app);
            sb.append("last sync: ").append(p.lastSyncMs() == 0 ? "never" : Format.ago(app, p.lastSyncMs()))
                    .append(p.lastSyncOk() ? "" : " (failed)").append('\n');
            sb.append("outbox:");
            for (Map.Entry<String, Integer> e : store.outboxCounts(Outbox.SEND_ORDER).entrySet()) {
                sb.append(' ').append(e.getKey()).append('=').append(e.getValue());
            }
            sb.append('\n');
            FakeServer fake = ApiProvider.fake(app);
            if (fake != null) sb.append("server received: ").append(fake.receivedCounts()).append('\n');
            for (ModelRow m : ModelManager.rows(store)) {
                sb.append("model ").append(m.modelId).append(": ").append(m.status);
                if (m.reason != null) sb.append(" (").append(m.reason).append(')');
                sb.append('\n');
            }
            String text = sb.toString().trim();
            CareLoopApp.main(() -> {
                if (binding != null) binding.debugStatus.setText(text);
            });
        });
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
