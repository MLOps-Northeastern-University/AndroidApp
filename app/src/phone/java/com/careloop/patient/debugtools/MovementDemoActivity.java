package com.careloop.patient.debugtools;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;

import com.careloop.patient.core.watch.ChunkBuilder;
import com.careloop.patient.core.watch.MovementMetrics;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Debug and staging builds only: a movement demo for people watching. The numbers are live the whole time the screen is
 * open, and a log of them (one row a second) is written for as long. A session adds the guided 2-minute protocol on top
 * of that: a big phase banner with a countdown and a beep at each change, and a raw file for the person taking part
 * (local labels P1 to P4), with a scoreboard of everyone who has been through. It never touches the outbox or the
 * server. The index is relative, not a diagnosis. Files go under the app's external folder (adb pull).
 */
public final class MovementDemoActivity extends Activity implements SensorEventListener {
    private static final int LEAD_S = 5;
    private static final int SESSION_S = 120;
    private static final int[] PHASE_END_S = {10, 50, 90, SESSION_S};
    private static final String[] PHASE_KEY = {"still_baseline", "arm_outstretched", "rest_counting_backward_by_7", "free_movement"};
    private static final String[] PHASE_TITLE = {"Hold still", "Arm out", "Rest and count", "Move freely"};
    private static final String[] PHASE_TEXT = {
            "Rest the hand and keep it still.",
            "Hold the arm straight out in front of you.",
            "Hand in your lap. Count backward from 100 by 7.",
            "Move the hand and arm any way you like.",
    };
    private static final int[] PHASE_COLOR = {0xFF546E7A, 0xFF00897B, 0xFF3949AB, 0xFFE65100};
    private static final int IDLE_COLOR = 0xFF37474F, LEAD_COLOR = 0xFF6D4C41;
    private static final String PROTOCOL = "0-10 s still baseline; 10-50 s arm outstretched; 50-90 s rest while counting backward by 7; "
            + "90-120 s free movement";
    private static final String LABEL = "Relative movement index (0 to 100), not a diagnosis";
    private static final float INDEX_FULL_SCALE = 100f;
    private static final String START_TEXT = "Start 2-minute session";

    /** Mean index per phase for each person who finished a session, since the app started. */
    private static final Map<String, double[]> SCORES = new LinkedHashMap<>();

    private final Handler ui = new Handler(Looper.getMainLooper());
    private HandlerThread thread;
    private Handler sensorHandler;
    private SensorManager sensors;
    private ToneGenerator tone;
    private RadioGroup who;
    private Button startStop;
    private LinearLayout banner;
    private TextView bannerTitle, bannerText, bannerClock, indexBig, splitText, gyroTile, jerkTile, entropyTile, results, hint;
    private DemoViews.Meter meter;
    private DemoViews.Split split;
    private DemoViews.Timeline timeline;
    private ChartView trace, indexChart;

    // Written on the sensor thread unless marked.
    private final MovementMetrics metrics = new MovementMetrics();
    private volatile boolean sessionOn;       // set on the main thread, read on the sensor thread
    private volatile long startNanos;         // elapsed-realtime nanoseconds at second 0 of the protocol
    private volatile BufferedWriter raw, log;
    private File rawFile, logFile;
    private String participant = "", device;
    private double offsetMs, gx, gy, gz;
    private int sinceTrace;
    private final double[] indexSum = new double[PHASE_END_S.length];
    private final int[] indexN = new int[PHASE_END_S.length];
    private int shownPhase = -2;              // main thread: the phase on the banner, for the beep at each change
    private float smoothIndex;                // main thread

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setTitle("Movement demo");
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        sensors = getSystemService(SensorManager.class);
        device = (Build.MANUFACTURER + " " + Build.MODEL).replace(',', ' ');
        ScrollView scroll = new ScrollView(this);
        LinearLayout col = Ui.column(this, scroll);
        setContentView(scroll);
        Ui.fitSystemBars(scroll);

        hint = Ui.text(this, "Phone on the back of the hand, screen out. The numbers below are always live. "
                + "Start a session to run the guided protocol and save a file.", false);
        col.addView(hint);
        who = new RadioGroup(this);
        who.setOrientation(RadioGroup.HORIZONTAL);
        for (int i = 1; i <= 4; i++) {
            RadioButton r = new RadioButton(this);
            r.setText("P" + i);
            r.setTextSize(18);
            r.setId(View.generateViewId());
            who.addView(r);
        }
        ((RadioButton) who.getChildAt(0)).setChecked(true);
        col.addView(who);
        startStop = Ui.button(this, START_TEXT, v -> toggleSession());
        col.addView(startStop);

        banner = new LinearLayout(this);
        banner.setOrientation(LinearLayout.VERTICAL);
        banner.setGravity(Gravity.CENTER_HORIZONTAL);
        int pad = Ui.dp(this, 16);
        banner.setPadding(pad, pad, pad, pad);
        bannerTitle = banner(26, true);
        bannerText = banner(16, false);
        bannerClock = banner(56, true);
        banner.addView(bannerTitle);
        banner.addView(bannerText);
        banner.addView(bannerClock);
        col.addView(banner, Ui.row(this, 16));
        timeline = new DemoViews.Timeline(this, PHASE_END_S, PHASE_COLOR);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 10));
        tl.topMargin = Ui.dp(this, 8);
        col.addView(timeline, tl);

        indexBig = Ui.text(this, "-", false);
        indexBig.setTextSize(72);
        indexBig.setTypeface(Typeface.DEFAULT_BOLD);
        indexBig.setGravity(Gravity.CENTER_HORIZONTAL);
        col.addView(indexBig, Ui.row(this, 16));
        meter = new DemoViews.Meter(this);
        col.addView(meter, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 22)));
        TextView caption = Ui.text(this, LABEL, false);
        caption.setGravity(Gravity.CENTER_HORIZONTAL);
        caption.setTextSize(13);
        col.addView(caption);

        col.addView(Ui.text(this, "Where the movement is", false), Ui.row(this, 12));
        split = new DemoViews.Split(this);
        col.addView(split, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 22)));
        splitText = Ui.text(this, "", false);
        splitText.setTextSize(13);
        col.addView(splitText);

        LinearLayout tiles = new LinearLayout(this);
        tiles.setOrientation(LinearLayout.HORIZONTAL);
        gyroTile = tile(tiles, "Turning\nrad/s");
        jerkTile = tile(tiles, "Sudden change\ng/s");
        entropyTile = tile(tiles, "Spread\n0 tone to 1 flat");
        col.addView(tiles, Ui.row(this, 12));

        col.addView(Ui.text(this, "Movement index, last 2 minutes", false), Ui.row(this, 12));
        indexChart = new ChartView(this, SESSION_S, INDEX_FULL_SCALE);
        col.addView(indexChart, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 150)));
        col.addView(Ui.text(this, "Live trace, last 10 seconds", false));
        trace = new ChartView(this, 500, 0.5f);
        col.addView(trace, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 90)));

        results = Ui.text(this, "", true);
        results.setPadding(0, Ui.dp(this, 16), 0, 0);
        col.addView(results);
        if (sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) == null) {
            startStop.setEnabled(false);
            hint.setText("This phone has no accelerometer.");
        }
        showIdle();
        showScores(null);
    }

    private TextView banner(int sp, boolean bold) {
        TextView t = new TextView(this);
        t.setTextColor(Color.WHITE);
        t.setTextSize(sp);
        t.setGravity(Gravity.CENTER_HORIZONTAL);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    /** A number with its small label, one third of a row. */
    private TextView tile(LinearLayout row, String label) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView n = new TextView(this);
        n.setText("-");
        n.setTextSize(28);
        n.setTypeface(Typeface.DEFAULT_BOLD);
        n.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView l = new TextView(this);
        l.setText(label);
        l.setTextSize(12);
        l.setGravity(Gravity.CENTER_HORIZONTAL);
        l.setAlpha(0.7f);
        box.addView(n);
        box.addView(l);
        row.addView(box, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        return n;
    }

    // ---- the sensors run while the screen is open

    @Override
    protected void onStart() {
        super.onStart();
        offsetMs = System.currentTimeMillis() - SystemClock.elapsedRealtimeNanos() / 1e6;
        openLog();
        thread = new HandlerThread("careloop-movement-demo");
        thread.start();
        sensorHandler = new Handler(thread.getLooper());
        sensors.registerListener(this, sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER), 10_000, sensorHandler);
        Sensor gyro = sensors.getDefaultSensor(Sensor.TYPE_GYROSCOPE);
        if (gyro != null) sensors.registerListener(this, gyro, 10_000, sensorHandler);
        try {
            tone = new ToneGenerator(AudioManager.STREAM_MUSIC, 70);
        } catch (RuntimeException e) {
            tone = null;   // no sound; the banner still changes
        }
        ui.post(ticker);
    }

    @Override
    protected void onStop() {
        ui.removeCallbacks(ticker);
        if (sessionOn) endSession(true);
        sensors.unregisterListener(this);
        if (thread != null) {
            thread.quitSafely();
            thread = null;
        }
        BufferedWriter l = log;
        log = null;
        closeQuietly(l);
        if (tone != null) {
            tone.release();
            tone = null;
        }
        super.onStop();
    }

    private void openLog() {
        File dir = getExternalFilesDir("demo");
        if (dir == null) return;
        logFile = new File(dir, "live_metrics_" + stamp() + ".csv");
        try {
            BufferedWriter w = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(logFile), StandardCharsets.UTF_8));
            w.write("# CareLoop movement demo, one row a second while the screen is open (debug and staging builds). Not a diagnosis.\n");
            w.write("# device=" + device + "\n");
            w.write("t_ms,mode,participant,index,power_1_4hz_g2,power_4_8hz_g2,ratio_1_4_to_4_8,spectral_entropy,gyro_rms_rad_s,jerk_rms_g_s\n");
            log = w;
        } catch (IOException e) {
            log = null;
        }
    }

    @Override
    public void onSensorChanged(SensorEvent e) {
        if (e.sensor.getType() == Sensor.TYPE_GYROSCOPE) {
            gx = e.values[0];
            gy = e.values[1];
            gz = e.values[2];
            metrics.setGyro(gx, gy, gz);
            return;
        }
        long t = e.timestamp;
        double g = ChunkBuilder.STANDARD_GRAVITY, ax = e.values[0] / g, ay = e.values[1] / g, az = e.values[2] / g;
        double tMs = offsetMs + t / 1e6;
        boolean on = sessionOn;
        double s = on ? (t - startNanos) / 1e9 : -1;
        if (on && s >= SESSION_S) {
            sessionOn = false;
            on = false;
            ui.post(() -> endSession(false));
        }
        int phase = on && s >= 0 ? phaseAt(s) : -1;
        BufferedWriter w = raw;
        if (phase >= 0 && w != null) {
            try {
                w.write(String.format(Locale.ROOT, "%.1f,%.5f,%.5f,%.5f,%.5f,%.5f,%.5f,%s,%s,%s%n",
                        tMs, ax, ay, az, gx, gy, gz, PHASE_KEY[phase], participant, device));
            } catch (IOException ex) {
                raw = null;   // the file is as complete as it got
            }
        }
        MovementMetrics.Result r = metrics.add(tMs, ax, ay, az);
        if (++sinceTrace >= 2) {   // about 50 points a second on the trace
            sinceTrace = 0;
            trace.push((float) metrics.lastBandMagnitude());
            trace.postInvalidate();
        }
        if (r == null) return;
        String mode = phase >= 0 ? PHASE_KEY[phase] : on ? "lead_in" : "live";
        BufferedWriter l = log;
        if (l != null) {
            try {
                l.write(String.format(Locale.ROOT, "%.1f,%s,%s,%.2f,%.6f,%.6f,%s,%s,%.4f,%.3f%n", tMs, mode, phase >= 0 ? participant : "",
                        r.index, r.lowPower, r.highPower, num(r.ratio, "%.3f"), num(r.entropy, "%.3f"), r.gyroRms, r.jerkRms));
                l.flush();
            } catch (IOException ex) {
                log = null;
            }
        }
        if (phase >= 0) {
            synchronized (indexSum) {
                indexSum[phase] += r.index;
                indexN[phase]++;
            }
        }
        indexChart.push((float) r.index);
        indexChart.postInvalidate();
        ui.post(() -> show(r));
    }

    @Override public void onAccuracyChanged(Sensor s, int accuracy) {}

    private static String num(double v, String f) { return Double.isNaN(v) ? "" : String.format(Locale.ROOT, f, v); }

    private static int phaseAt(double s) {
        for (int i = 0; i < PHASE_END_S.length; i++) if (s < PHASE_END_S[i]) return i;
        return PHASE_END_S.length - 1;
    }

    // ---- the picture, on the main thread

    /** The numbers of the newest second. */
    private void show(MovementMetrics.Result r) {
        smoothIndex = smoothIndex * 0.4f + (float) r.index * 0.6f;
        indexBig.setText(String.format(Locale.ROOT, "%.0f", smoothIndex));
        meter.set(smoothIndex / INDEX_FULL_SCALE);
        float total = (float) (r.lowPower + r.highPower);
        if (total < 1e-6f) {
            split.set(Float.NaN);
            splitText.setText("Too still to split");
        } else {
            float slow = (float) r.lowPower / total;
            split.set(slow);
            splitText.setText(String.format(Locale.ROOT, "slower (1-4 Hz) %.0f%%      faster (4-8 Hz) %.0f%%", slow * 100, (1 - slow) * 100));
        }
        gyroTile.setText(String.format(Locale.ROOT, "%.2f", r.gyroRms));
        jerkTile.setText(String.format(Locale.ROOT, "%.1f", r.jerkRms));
        entropyTile.setText(Double.isNaN(r.entropy) ? "-" : String.format(Locale.ROOT, "%.2f", r.entropy));
    }

    /** Every 200 ms: the banner, the countdown, the timeline, and the beep when the phase changes. */
    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            if (sessionOn) {
                double s = (SystemClock.elapsedRealtimeNanos() - startNanos) / 1e9;
                int phase = s < 0 ? -1 : phaseAt(s);
                if (phase != shownPhase) {
                    shownPhase = phase;
                    cue();
                    if (phase >= 0) indexChart.setMarkers(new float[]{10f / SESSION_S, 50f / SESSION_S, 90f / SESSION_S});
                }
                if (s < 0) {
                    paint(LEAD_COLOR, "Get ready", "Strap on, hand ready. Starting in...", String.valueOf((int) Math.ceil(-s)));
                    timeline.set(-1);
                } else {
                    int left = Math.max(0, (int) Math.ceil(PHASE_END_S[phase] - s));
                    paint(PHASE_COLOR[phase], PHASE_TITLE[phase], PHASE_TEXT[phase], left + " s");
                    timeline.set((float) s);
                }
            }
            ui.postDelayed(this, 200);
        }
    };

    private void paint(int color, String title, String text, String clock) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(Ui.dp(this, 16));
        banner.setBackground(bg);
        bannerTitle.setText(title);
        bannerText.setText(text);
        bannerClock.setText(clock);
        bannerClock.setVisibility(clock.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void showIdle() {
        paint(IDLE_COLOR, "Live", "Move the hand: the numbers follow it.", "");
        timeline.set(-1);
        shownPhase = -2;
    }

    /** A short beep and a tap of the phone at each change, so people look up from the hand. */
    private void cue() {
        if (tone != null) tone.startTone(ToneGenerator.TONE_PROP_BEEP, 150);
        banner.performHapticFeedback(HapticFeedbackConstants.CONFIRM);
    }

    // ---- the session on top

    private void toggleSession() {
        if (sessionOn) endSession(true);
        else beginSession();
    }

    private void beginSession() {
        participant = ((RadioButton) who.findViewById(who.getCheckedRadioButtonId())).getText().toString();
        File dir = getExternalFilesDir("demo");
        if (dir == null) {
            hint.setText("No storage for the session file.");
            return;
        }
        rawFile = new File(dir, "session_" + participant + "_" + stamp() + ".csv");
        try {
            BufferedWriter w = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(rawFile), StandardCharsets.UTF_8));
            boolean hasGyro = sensors.getDefaultSensor(Sensor.TYPE_GYROSCOPE) != null;
            w.write("# CareLoop movement demo session (debug and staging builds). Not a diagnosis.\n");
            w.write("# participant=" + participant + "\n# device=" + device + "\n");
            w.write("# start_epoch_ms=" + System.currentTimeMillis() + "\n");
            w.write("# accel: g, the phone's own axes (x right, y up the screen, z out of the screen); gyro: rad/s, same axes"
                    + (hasGyro ? "" : " (NO GYROSCOPE: gyro columns are 0)") + "\n");
            w.write("# protocol: " + PROTOCOL + "\n");
            w.write("t_ms,ax_g,ay_g,az_g,gx_rad_s,gy_rad_s,gz_rad_s,phase,participant,device\n");
            raw = w;
        } catch (IOException e) {
            hint.setText("Could not open the session file: " + e.getClass().getSimpleName());
            return;
        }
        synchronized (indexSum) {
            java.util.Arrays.fill(indexSum, 0);
            java.util.Arrays.fill(indexN, 0);
        }
        indexChart.clear();
        results.setText("");
        shownPhase = -2;
        startNanos = SystemClock.elapsedRealtimeNanos() + LEAD_S * 1_000_000_000L;
        sessionOn = true;
        startStop.setText("Stop session");
        for (int i = 0; i < who.getChildCount(); i++) who.getChildAt(i).setEnabled(false);
    }

    /** On the main thread: closes the file, banks the person's phase means, and goes back to live. */
    private void endSession(boolean early) {
        if (startStop.getText().toString().equals(START_TEXT)) return;   // already ended
        sessionOn = false;
        BufferedWriter w = raw;
        raw = null;
        closeQuietly(w);
        double[] means = new double[PHASE_END_S.length];
        synchronized (indexSum) {
            for (int i = 0; i < means.length; i++) means[i] = indexN[i] == 0 ? Double.NaN : indexSum[i] / indexN[i];
        }
        if (!early) {
            SCORES.put(participant, means);
            cue();
        }
        showIdle();
        indexChart.setMarkers(null);
        startStop.setText(START_TEXT);
        for (int i = 0; i < who.getChildCount(); i++) who.getChildAt(i).setEnabled(true);
        showScores(early ? "Stopped early. " + participant + " is not on the scoreboard.\n\n" : participant + " finished.\n\n");
        if (rawFile != null) {
            results.append("\nSaved: " + rawFile.getAbsolutePath() + "\nadb pull " + rawFile.getAbsolutePath() + "\n");
        }
    }

    /** The scoreboard: each person's mean index in each part of the protocol. */
    private void showScores(String lead) {
        StringBuilder sb = new StringBuilder(lead == null ? "" : lead);
        sb.append("Mean movement index per part\n");
        sb.append(String.format(Locale.ROOT, "%-4s %6s %6s %6s %6s%n", "", "still", "out", "rest", "free"));
        for (int p = 1; p <= 4; p++) {
            String name = "P" + p;
            double[] m = SCORES.get(name);
            sb.append(String.format(Locale.ROOT, "%-4s", name));
            for (int i = 0; i < PHASE_END_S.length; i++) {
                sb.append(m == null || Double.isNaN(m[i]) ? String.format(Locale.ROOT, " %6s", "-")
                        : String.format(Locale.ROOT, " %6.0f", m[i]));
            }
            sb.append('\n');
        }
        sb.append("\n").append(LABEL).append("\nLive log: ").append(logFile == null ? "-" : logFile.getName());
        results.setText(sb);
    }

    private static String stamp() { return new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(new Date()); }

    private static void closeQuietly(BufferedWriter w) {
        if (w == null) return;
        try {
            w.close();
        } catch (IOException ignored) {
            // the file is as complete as it got
        }
    }
}
