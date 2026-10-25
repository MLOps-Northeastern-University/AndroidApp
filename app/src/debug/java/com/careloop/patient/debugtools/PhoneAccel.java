package com.careloop.patient.debugtools;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;

import com.careloop.patient.Prefs;
import com.careloop.patient.core.plan.CarePlan;
import com.careloop.patient.core.watch.AccelChunk;
import com.careloop.patient.core.watch.ChunkBuilder;
import com.careloop.patient.core.watch.WatchConfig;
import com.careloop.patient.data.LocalStore;
import com.careloop.patient.watch.WatchChunks;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Debug builds only: the phone-only test path. Records the phone's own accelerometer for two minutes at the plan's
 * rate, through the same ChunkBuilder the watch uses, and saves the chunks through WatchChunks as if the watch had
 * sent them. Hold the phone, or strap it to a wrist, and keep the app open. Blocking.
 */
public final class PhoneAccel {
    public static final Duration SPAN = Duration.ofMinutes(2);

    private PhoneAccel() {}

    public static boolean isAvailable(Context ctx) {
        SensorManager sm = ctx.getSystemService(SensorManager.class);
        return sm != null && sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) != null;
    }

    public static String run(Context ctx) {
        Context app = ctx.getApplicationContext();
        CarePlan plan = LocalStore.get(app).carePlan();
        if (!Prefs.get(app).isEnrolled() || plan == null || !plan.wantsWatch()) {
            return "Enroll with a plan that records the watch first (DEMO-PARK).";
        }
        SensorManager sm = app.getSystemService(SensorManager.class);
        Sensor accel = sm == null ? null : sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        if (accel == null) return "This phone has no accelerometer.";
        WatchConfig cfg = plan.settings.watch;
        List<AccelChunk> chunks = new ArrayList<>();
        ChunkBuilder b = new ChunkBuilder(cfg, chunks::add);
        // Event times count from boot; this turns them into epoch milliseconds.
        double bootMs = System.currentTimeMillis() - SystemClock.elapsedRealtimeNanos() / 1e6;
        int[] events = {0};
        SensorEventListener l = new SensorEventListener() {
            @Override public void onSensorChanged(SensorEvent e) {
                b.add(bootMs + e.timestamp / 1e6, e.values[0], e.values[1], e.values[2]);
                events[0]++;
            }
            @Override public void onAccuracyChanged(Sensor s, int accuracy) {}
        };
        HandlerThread thread = new HandlerThread("phone-accel");
        thread.start();
        Handler h = new Handler(thread.getLooper());
        sm.registerListener(l, accel, 1_000_000 / cfg.rateHz, h);
        SystemClock.sleep(SPAN.toMillis());
        sm.unregisterListener(l);
        // The flush runs on the sensor thread after any event still queued there.
        h.post(b::flush);
        thread.quitSafely();
        try {
            thread.join(5000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        int saved = 0, samples = 0;
        try {
            for (AccelChunk c : chunks) {
                WatchChunks.save(app, c.encode());
                saved++;
                samples += c.samples();
            }
        } catch (IOException e) {
            return "Saved " + saved + " chunks, then: " + e.getMessage();
        }
        return String.format(Locale.US, "Recorded %d sensor events into %d chunks (%d samples at %d Hz). Sync to send them.",
                events[0], saved, samples, cfg.rateHz);
    }
}
