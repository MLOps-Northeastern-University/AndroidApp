package com.careloop.patient.debugtools;

import android.app.Activity;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.careloop.patient.core.watch.AxisRemap;
import com.careloop.patient.core.watch.ChunkBuilder;
import com.careloop.patient.core.watch.OrientationCheck;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Debug and staging builds only: ten seconds in each of four poses, with the phone strapped on as for a recording. For
 * each pose: the mean gravity in the phone's axes and in the model's, and what the server's wear-bout rule (X above 0 g
 * means "turned round", flip X and Y) would decide from it. The numbers go on the screen and into a plain file.
 * Nothing is recorded as a chunk or sent.
 */
public final class OrientationCheckActivity extends Activity implements SensorEventListener {
    private static final String[] POSES = {
            "Arm hanging",
            "Forearm resting palm down on a table",
            "Arm raised forward",
            "Phone face up, flat on a table (take it off the hand)",
    };
    private static final int LEAD_S = 5, HOLD_S = 10;
    private static final double NEAR_ZERO_G = 0.05;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final StringBuilder report = new StringBuilder();
    private SensorManager sensors;
    private TextView status, results;
    private Button start;
    private int pose;
    private OrientationCheck.Pose sum;
    private long firstNanos, lastNanos;
    private boolean capturing;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setTitle("Orientation check");
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        sensors = getSystemService(SensorManager.class);
        ScrollView scroll = new ScrollView(this);
        LinearLayout col = Ui.column(this, scroll);
        setContentView(scroll);
        Ui.fitSystemBars(scroll);
        col.addView(Ui.text(this, "Phone on the back of the hand, screen out, top edge toward the fingers. For each pose: tap Start, "
                + "get into the pose during the " + LEAD_S + " s lead-in, then hold still for " + HOLD_S + " s. "
                + "Axes: " + AxisRemap.PHONE.describe(), false));
        status = Ui.text(this, "", false);
        col.addView(status);
        start = Ui.button(this, "", v -> beginPose());
        col.addView(start);
        results = Ui.text(this, "", true);
        results.setPadding(0, Ui.dp(this, 16), 0, 0);
        col.addView(results);
        report.append("Orientation check, ").append(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(new Date()))
                .append("\ndevice: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
                .append("\naxes: ").append(AxisRemap.PHONE.describe()).append("  (determinant ")
                .append((int) AxisRemap.PHONE.determinant()).append(")\n\n");
        showNext();
    }

    private void showNext() {
        if (pose >= POSES.length) {
            status.setText("Done.");
            start.setEnabled(false);
            start.setText("Done");
            return;
        }
        status.setText("Pose " + (pose + 1) + " of " + POSES.length + ": " + POSES[pose]);
        start.setEnabled(sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) != null);
        start.setText("Start pose " + (pose + 1));
    }

    private void beginPose() {
        start.setEnabled(false);
        countdown(LEAD_S);
    }

    private void countdown(int left) {
        if (left > 0) {
            status.setText("Pose " + (pose + 1) + ": " + POSES[pose] + "\nGet into position: " + left);
            ui.postDelayed(() -> countdown(left - 1), 1000);
            return;
        }
        status.setText("Pose " + (pose + 1) + ": hold still for " + HOLD_S + " s");
        sum = new OrientationCheck.Pose();
        firstNanos = 0;
        capturing = true;
        sensors.registerListener(this, sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER), 10_000);
        ui.postDelayed(this::finishPose, HOLD_S * 1000L);
    }

    @Override
    public void onSensorChanged(SensorEvent e) {
        if (!capturing) return;
        if (firstNanos == 0) firstNanos = e.timestamp;
        lastNanos = e.timestamp;
        double g = ChunkBuilder.STANDARD_GRAVITY;
        sum.add(e.values[0] / g, e.values[1] / g, e.values[2] / g);
    }

    @Override public void onAccuracyChanged(Sensor s, int accuracy) {}

    private void finishPose() {
        capturing = false;
        sensors.unregisterListener(this);
        AxisRemap remap = AxisRemap.PHONE;
        double[] p = sum.phoneMean(), m = sum.modelMean(remap);
        double hz = sum.samples() > 1 && lastNanos > firstNanos ? (sum.samples() - 1) / ((lastNanos - firstNanos) / 1e9) : 0;
        boolean turned = sum.serverSaysTurned(remap);
        StringBuilder r = new StringBuilder();
        r.append(pose + 1).append(". ").append(POSES[pose]).append('\n');
        r.append(String.format(Locale.ROOT, "   phone mean g  x=%+.3f  y=%+.3f  z=%+.3f%n", p[0], p[1], p[2]));
        r.append(String.format(Locale.ROOT, "   model mean g  X=%+.3f  Y=%+.3f  Z=%+.3f%n", m[0], m[1], m[2]));
        r.append(String.format(Locale.ROOT, "   server rule: X %s 0 g -> %s%n", m[0] > 0 ? ">" : "<=",
                turned ? "TURNED ROUND" : "not turned"));
        if (Math.abs(m[0]) < NEAR_ZERO_G) {
            r.append(String.format(Locale.ROOT, "   |X| < %.2f g: near the rule's edge, can flip%n", NEAR_ZERO_G));
        }
        if (pose == POSES.length - 1) {
            r.append(String.format(Locale.ROOT, "   face up: raw z %s, model Z %s%n", p[2] > 0 ? "positive" : "NEGATIVE",
                    m[2] > 0 ? "positive" : "NEGATIVE"));
        }
        r.append(String.format(Locale.ROOT, "   %d samples, %.1f Hz%n%n", sum.samples(), hz));
        report.append(r);
        results.append(r);
        pose++;
        if (pose >= POSES.length) save();
        showNext();
    }

    /** A plain file under the app's own external folder, so adb pull reaches it. */
    private void save() {
        File dir = getExternalFilesDir(null);
        if (dir == null) return;
        File f = new File(dir, "orientation_check_" + new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(new Date()) + ".txt");
        try (FileOutputStream os = new FileOutputStream(f)) {
            os.write(report.toString().getBytes(StandardCharsets.UTF_8));
            results.append("Saved: " + f.getAbsolutePath() + "\nadb pull " + f.getAbsolutePath() + "\n");
        } catch (IOException e) {
            results.append("Could not save the file: " + e.getClass().getSimpleName() + "\n");
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (!capturing) showNext();   // a pose cut short by leaving the screen starts again
    }

    @Override
    protected void onStop() {
        capturing = false;
        sensors.unregisterListener(this);
        ui.removeCallbacksAndMessages(null);
        super.onStop();
    }
}
