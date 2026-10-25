package com.careloop.patient.wear;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;

import com.careloop.patient.core.watch.WatchConfig;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.Locale;

/**
 * The watch's one screen: whether it is recording, which wrist, and what is waiting for the phone, with Start and
 * Pause. Enrolling and stopping for good happen on the phone; Pause is the patient's own switch here.
 */
public final class MainActivity extends Activity {
    static final String TAG = "CareLoopWatch";

    private TextView status, wrist, queued;
    private Button toggle;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        status = findViewById(R.id.status);
        wrist = findViewById(R.id.wrist);
        queued = findViewById(R.id.queued);
        toggle = findViewById(R.id.toggle);
        toggle.setOnClickListener(v -> {
            WatchPrefs prefs = WatchPrefs.get(this);
            if (prefs.paused()) {
                if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
                }
                prefs.setPaused(false);
                Notes.cancelAsk(this);
                startForegroundService(new Intent(this, RecorderService.class));   // allowed: this screen is open
            } else {
                prefs.setPaused(true);
                stopService(new Intent(this, RecorderService.class));
            }
            render();
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        WatchPrefs prefs = WatchPrefs.get(this);
        if (prefs.shouldRecord()) {
            // Opened from the start prompt, or after the watch stopped it: this is a foreground start.
            Notes.cancelAsk(this);
            startForegroundService(new Intent(this, RecorderService.class));
        }
        render();
    }

    private void render() {
        WatchPrefs prefs = WatchPrefs.get(this);
        WatchConfig cfg = prefs.config();
        if (!prefs.enabled()) {
            status.setText(R.string.status_not_set_up);
            wrist.setVisibility(View.GONE);
            queued.setVisibility(View.GONE);
            toggle.setVisibility(View.GONE);
            return;
        }
        DateTimeFormatter f = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(Locale.getDefault());
        if (prefs.paused()) status.setText(R.string.status_paused);
        else if (cfg.recordsAt(LocalTime.now())) status.setText(getString(R.string.status_recording, cfg.to.format(f)));
        else status.setText(getString(R.string.status_waiting, cfg.from.format(f)));
        wrist.setVisibility(View.VISIBLE);
        wrist.setText(getString(R.string.status_wrist, getString(wristName(cfg.wrist))));
        int n = ChunkQueue.names(this).size();
        queued.setVisibility(n > 0 ? View.VISIBLE : View.GONE);
        queued.setText(getResources().getQuantityString(R.plurals.status_queued, n, n));
        toggle.setVisibility(View.VISIBLE);
        toggle.setText(prefs.paused() ? R.string.start : R.string.pause);
    }

    private static int wristName(String w) {
        if (WatchConfig.LEFT.equals(w)) return R.string.wrist_left;
        if (WatchConfig.RIGHT.equals(w)) return R.string.wrist_right;
        if (WatchConfig.LEAST_AFFECTED.equals(w)) return R.string.wrist_least_affected;
        return R.string.wrist_most_affected;
    }
}
