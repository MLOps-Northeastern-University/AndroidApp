package com.careloop.patient.debugtools;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.LifecycleOwner;

import com.careloop.patient.BuildConfig;
import com.careloop.patient.CareLoopApp;
import com.careloop.patient.R;
import com.careloop.patient.databinding.DemoPresetRowBinding;
import com.careloop.patient.databinding.DemoPresetsPanelBinding;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Demo tools' "Demo patients (live)": each demo patient as a one-tap preset. A tap downloads its files when needed
 * (with progress) and starts the live replay; a tap on the one replaying opens the live feed. Each has "Delete
 * downloaded data"; the base URL, the list reload and "Delete all demo data" sit under Advanced.
 */
final class DemoPresets {
    private final Fragment f;
    private final ViewGroup slot;
    private final Context app;
    private DemoPresetsPanelBinding panel;
    private List<ReplayFormat.Patient> patients = new ArrayList<>();
    private final Map<String, DemoPresetRowBinding> rows = new LinkedHashMap<>();
    private String busyId;   // downloading, then starting
    private boolean alive = true;

    DemoPresets(Fragment f, ViewGroup slot) {
        this.f = f;
        this.slot = slot;
        this.app = f.requireContext().getApplicationContext();
    }

    void start() {
        panel = DemoPresetsPanelBinding.inflate(LayoutInflater.from(f.requireContext()), slot, true);
        f.getViewLifecycleOwner().getLifecycle().addObserver(new DefaultLifecycleObserver() {
            @Override public void onDestroy(@NonNull LifecycleOwner owner) { alive = false; }
        });
        CareLoopApp.CHANGED.observe(f.getViewLifecycleOwner(), t -> refresh());
        String url = DemoReplay.baseUrl(app);
        panel.demoUrl.setText(url.equals(BuildConfig.REPLAY_BASE_URL) ? "" : url);
        panel.demoAdvancedToggle.setOnClickListener(v ->
                panel.demoAdvanced.setVisibility(panel.demoAdvanced.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE));
        panel.demoReload.setOnClickListener(v -> {
            CharSequence typed = panel.demoUrl.getText();
            DemoReplay.setBaseUrl(app, typed == null ? "" : typed.toString());
            load(true);
        });
        panel.demoDeleteAll.setOnClickListener(v -> new MaterialAlertDialogBuilder(f.requireContext())
                .setTitle(R.string.demo_delete_all)
                .setMessage(deleteAllMessage(DemoReplay.replayingId(app)))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.demo_delete_all, (d, w) -> CareLoopApp.io(() -> {
                    say(DemoReplay.deleteAll(app));
                    CareLoopApp.main(() -> load(true));   // the list again (small), not the day files
                }))
                .show());
        panel.demoRunningFeed.setOnClickListener(v -> LiveFeedActivity.open(v.getContext()));
        panel.demoRunningStop.setOnClickListener(v -> CareLoopApp.io(() -> DemoReplay.stop(app)));
        load(false);
    }

    /** The demo patients, from the list downloaded last or (when there is none, or asked) from the base URL. */
    private void load(boolean fromNetwork) {
        if (!alive) return;
        message(f.getString(R.string.demo_loading));
        String base = DemoReplay.baseUrl(app);
        CareLoopApp.io(() -> {
            List<ReplayFormat.Patient> all = fromNetwork ? null : DemoReplay.patients(app);
            String problem = null;
            if (all == null) {
                try {
                    ReplayDownloader.fetchManifest(DemoReplay.dir(app), base);
                    all = DemoReplay.patients(app);
                } catch (Exception e) {
                    problem = "Could not load the demo patients: " + e.getMessage();
                }
            }
            List<ReplayFormat.Patient> demo = ReplayFormat.demoPatients(all);
            String note = problem != null ? problem : demo.isEmpty() ? "The list has no demo patients."
                    : f.getString(R.string.demo_before);
            CareLoopApp.main(() -> {
                if (!alive) return;
                patients = demo;
                buildRows();
                message(note);
                refresh();
            });
        });
    }

    private void buildRows() {
        panel.demoPresets.removeAllViews();
        rows.clear();
        LayoutInflater inflater = LayoutInflater.from(f.requireContext());
        for (ReplayFormat.Patient p : patients) {
            DemoPresetRowBinding r = DemoPresetRowBinding.inflate(inflater, panel.demoPresets, true);
            r.presetId.setText(p.id);
            r.presetSummary.setText(shortSummary(p.summary));
            r.presetMeds.setText(prescription(p));
            r.presetCard.setOnClickListener(v -> tap(p));
            r.presetAction.setOnClickListener(v -> tap(p));
            r.presetDelete.setOnClickListener(v -> confirmDelete(p));
            rows.put(p.id, r);
        }
    }

    /** Each row's state, what is replaying, and the room the files take. */
    private void refresh() {
        if (!alive || panel == null) return;
        List<ReplayFormat.Patient> list = patients;
        CareLoopApp.io(() -> {
            Map<String, Long> bytes = new HashMap<>();
            Map<String, Boolean> here = new HashMap<>();
            for (ReplayFormat.Patient p : list) {
                bytes.put(p.id, DemoReplay.patientBytes(app, p));
                here.put(p.id, DemoReplay.isDownloaded(app, p));
            }
            String replaying = DemoReplay.replayingId(app);
            String rec = DemoReplay.recordingNow(app);
            String running = replaying == null ? null : "Live now: " + replaying + (rec == null ? "" : ", " + lower(rec));
            String storage = "Demo data on this phone: " + ReplayStorage.size(DemoReplay.storageBytes(app));
            CareLoopApp.main(() -> {
                if (!alive) return;
                panel.demoRunning.setVisibility(running == null ? View.GONE : View.VISIBLE);
                if (running != null) panel.demoRunningText.setText(running);
                panel.demoStorage.setText(storage);
                for (ReplayFormat.Patient p : list) {
                    DemoPresetRowBinding r = rows.get(p.id);
                    if (r != null) renderRow(r, p, Boolean.TRUE.equals(here.get(p.id)), bytes.get(p.id), p.id.equals(replaying));
                }
            });
        });
    }

    private void renderRow(DemoPresetRowBinding r, ReplayFormat.Patient p, boolean downloaded, Long local, boolean live) {
        long have = local == null ? 0 : local;
        boolean busy = p.id.equals(busyId);
        String meta = String.format(Locale.US, "%d days \u00b7 %s", p.dayCount(), ReplayStorage.size(p.totalBytes()));
        if (downloaded) meta += " \u00b7 downloaded";
        else if (have > 0) meta += " \u00b7 " + ReplayStorage.size(have) + " so far";
        else meta += " \u00b7 not downloaded";
        r.presetMeta.setText(meta);
        r.presetBadge.setVisibility(live || downloaded ? View.VISIBLE : View.GONE);
        r.presetBadge.setText(live ? "Live" : "Downloaded");
        r.presetCard.setStrokeColor(com.google.android.material.color.MaterialColors.getColor(r.presetCard,
                live ? androidx.appcompat.R.attr.colorPrimary : com.google.android.material.R.attr.colorOutlineVariant));
        r.presetAction.setText(live ? "Open live feed" : downloaded ? "Start live" : "Download and start");
        r.presetAction.setEnabled(!busy && (busyId == null || live));
        r.presetCard.setEnabled(!busy);
        r.presetDelete.setVisibility(have > 0 && !busy ? View.VISIBLE : View.GONE);
        if (!busy) {
            r.presetProgress.setVisibility(View.GONE);
            r.presetStatus.setVisibility(View.GONE);
        }
    }

    private void tap(ReplayFormat.Patient p) {
        if (busyId != null) {
            say("Wait for " + busyId + " to finish downloading.");
            return;
        }
        String replaying = DemoReplay.replayingId(app);
        if (p.id.equals(replaying)) {
            LiveFeedActivity.open(f.requireContext());
        } else if (replaying != null) {
            // The phone is one enrolled patient: one replay at a time.
            new MaterialAlertDialogBuilder(f.requireContext())
                    .setTitle(switchQuestion(replaying, p.id))
                    .setMessage("This phone is one enrolled patient, so one replay plays at a time. " + p.id
                            + " starts now, on the phone's clock. What " + replaying + " sent stays in the Backend.")
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton("Stop and start", (d, w) -> go(p, true))
                    .show();
        } else {
            go(p, false);
        }
    }

    /** Downloads what is missing, then starts the replay. */
    private void go(ReplayFormat.Patient p, boolean stopFirst) {
        DemoPresetRowBinding r = rows.get(p.id);
        busyId = p.id;
        DemoReplay.setChosen(app, p.id);
        if (r != null) {
            r.presetProgress.setIndeterminate(true);
            r.presetProgress.setVisibility(View.VISIBLE);
            r.presetStatus.setVisibility(View.VISIBLE);
            String ready = "Getting ready...";
            r.presetStatus.setText(ready);
        }
        refresh();
        String base = DemoReplay.baseUrl(app);
        CareLoopApp.io(() -> {
            String result;
            try {
                if (stopFirst) DemoReplay.stop(app);
                if (!DemoReplay.isDownloaded(app, p)) {
                    ReplayDownloader.download(DemoReplay.dir(app), base, p, (file, files, done, total) -> {
                        int permille = total == 0 ? 1000 : (int) (done * 1000 / total);
                        String line = String.format(Locale.US, "Downloading day file %d of %d: %s of %s", file, files,
                                ReplayStorage.size(done), ReplayStorage.size(total));
                        CareLoopApp.main(() -> {
                            if (!alive || r == null) return;
                            r.presetProgress.setIndeterminate(false);
                            r.presetProgress.setProgressCompat(permille, true);
                            r.presetStatus.setText(line);
                        });
                    });
                }
                boolean phoneWatch = PhoneWatch.isOn(app);
                String problem = DemoReplay.start(app);
                result = problem != null ? problem : p.id + " is replaying live, on the phone's clock."
                        + (phoneWatch ? " Use this phone as the watch is off now (one watch at a time)." : "");
            } catch (Exception e) {
                result = "Download stopped: " + e.getMessage() + ". Tap " + p.id + " again to go on.";
            }
            String said = result;
            CareLoopApp.main(() -> {
                busyId = null;
                if (!alive) return;
                say(said);
                refresh();
            });
        });
    }

    private void message(String s) {
        panel.demoMessage.setText(s);
        panel.demoMessage.setVisibility(s == null || s.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void say(String s) {
        CareLoopApp.main(() -> {
            if (alive && slot.isAttachedToWindow()) Snackbar.make(slot, s, Snackbar.LENGTH_LONG).setTextMaxLines(5).show();
        });
    }

    /** Per-preset delete: asks first, and says when it stops the replay playing. */
    private void confirmDelete(ReplayFormat.Patient p) {
        boolean playing = p.id.equals(DemoReplay.replayingId(app));
        new MaterialAlertDialogBuilder(f.requireContext())
                .setTitle(playing ? p.id + " is playing. Stop it and delete its data?" : "Delete " + p.id + "'s data?")
                .setMessage("Removes its downloaded files from this phone. What it sent stays in the Backend.")
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(playing ? "Stop and delete" : "Delete", (d, w) -> CareLoopApp.io(() -> say(DemoReplay.delete(app, p.id))))
                .show();
    }

    /** "COPS-41 is playing. Stop it and start COPS-50?" */
    static String switchQuestion(String playing, String next) {
        return playing + " is playing. Stop it and start " + next + "?";
    }

    /** What "Delete all demo data" does, for its dialog. */
    static String deleteAllMessage(String playing) {
        return (playing != null ? "Stops the replay of " + playing + ", then removes" : "Removes")
                + " every downloaded demo patient and the live feed from this phone, and demo mode ends."
                + " Data already sent to the Backend stays there.";
    }

    static String lower(String s) { return s.isEmpty() ? s : Character.toLowerCase(s.charAt(0)) + s.substring(1); }

    /** The summary without its trailing " · 8 days" (the row says the days with the size). */
    static String shortSummary(String summary) {
        return summary == null ? "" : summary.replaceFirst("\\s*\u00b7\\s*\\d+ days?\\s*$", "");
    }

    /** "In the portal: Levodopa/Carbidopa 100 mg at 08:00, 12:00; Ropinirole 2 mg at 08:00. Left side." */
    static String prescription(ReplayFormat.Patient p) {
        StringBuilder sb = new StringBuilder("In the portal: ");
        if (p.medicines.isEmpty()) sb.append("no medicines");
        for (int i = 0; i < p.medicines.size(); i++) {
            ReplayFormat.Medicine m = p.medicines.get(i);
            if (i > 0) sb.append("; ");
            sb.append(m.name);
            if (!m.dose.isEmpty()) sb.append(' ').append(m.dose);
            if (!m.times.isEmpty()) sb.append(" at ").append(String.join(", ", m.times));
        }
        String side = p.side == null || p.side.isEmpty() ? "right" : p.side;
        sb.append(". ").append(Character.toUpperCase(side.charAt(0))).append(side.substring(1)).append(" side.");
        return sb.toString();
    }
}
