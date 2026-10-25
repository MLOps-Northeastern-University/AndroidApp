package com.careloop.patient.wear;

import android.app.AlarmManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;

import com.careloop.patient.core.watch.AccelChunk;
import com.careloop.patient.core.watch.ChunkBuilder;
import com.careloop.patient.core.watch.WatchConfig;

import java.io.IOException;
import java.time.Duration;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Records the accelerometer while the phone says to, inside the recording hours, at the configured rate, and cuts
 * it into chunks with the same ChunkBuilder the phone's tests check. A foreground service of the health type, with
 * its notification, so the patient always sees it is on. Outside the hours the sensor is off and an alarm (not exact:
 * Doze may move it by some minutes) wakes it at the next start. It prefers the wake-up accelerometer, which batches
 * events in the sensor hub and wakes the watch only to hand them over; without one it holds a partial wake lock while
 * recording, which costs more battery. Chunks are sealed into the queue and sent on a thread of their own.
 */
public final class RecorderService extends Service {
    private static final int MAX_LATENCY_US = 5_000_000;   // batching in the sensor hub
    private static final long WAKE_LOCK_MS = Duration.ofHours(25).toMillis();

    private HandlerThread thread;
    private Handler handler;
    private ExecutorService io;
    private SensorManager sensors;
    private AlarmManager alarms;
    private PowerManager.WakeLock wakeLock;
    private ChunkBuilder builder;
    private String listeningWith;   // the config the sensor was started with, or null when it is off
    private double bootMs;          // the wall clock at boot, to turn event times into epoch milliseconds
    private Boolean shown;          // what the notification says now: listening or waiting
    private volatile boolean destroyed;

    private final AlarmManager.OnAlarmListener alarm = this::check;

    private final SensorEventListener listener = new SensorEventListener() {
        @Override public void onSensorChanged(SensorEvent e) {
            if (builder != null) builder.add(bootMs + e.timestamp / 1e6, e.values[0], e.values[1], e.values[2]);
        }
        @Override public void onAccuracyChanged(Sensor s, int accuracy) {}
    };

    /** Starts or stops the recorder to match what the phone and the patient said. */
    static void poke(Context ctx) {
        Context app = ctx.getApplicationContext();
        Intent i = new Intent(app, RecorderService.class);
        if (!WatchPrefs.get(app).shouldRecord()) {
            app.stopService(i);
            return;
        }
        try {
            app.startForegroundService(i);
        } catch (IllegalStateException e) {
            // Not allowed from the background on this watch (ForegroundServiceStartNotAllowedException): ask instead.
            Notes.askToStart(app);
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        startForeground(Notes.ID_RECORDING, Notes.recording(this, false), ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH);
        sensors = getSystemService(SensorManager.class);
        alarms = getSystemService(AlarmManager.class);
        wakeLock = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "careloop:recording");
        wakeLock.setReferenceCounted(false);
        io = Executors.newSingleThreadExecutor();
        thread = new HandlerThread("careloop-recorder");
        thread.start();
        handler = new Handler(thread.getLooper());
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        handler.post(this::check);
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        destroyed = true;
        alarms.cancel(alarm);
        handler.post(() -> {
            stopListening();
            io.execute(() -> Sender.pump(this));
            io.shutdown();
        });
        thread.quitSafely();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }

    /** On the recorder thread: listen or not, for the current hours and config, and set the alarm for the next change. */
    private void check() {
        if (destroyed) return;
        WatchPrefs prefs = WatchPrefs.get(this);
        if (!prefs.shouldRecord()) {
            stopListening();
            stopSelf();
            return;
        }
        WatchConfig cfg = prefs.config();
        boolean inHours = cfg.recordsAt(LocalTime.now());
        if (listeningWith != null && (!inHours || !listeningWith.equals(prefs.configJson()))) stopListening();
        if (inHours && listeningWith == null) startListening(cfg, prefs.configJson());
        boolean listening = listeningWith != null;
        if (shown == null || shown != listening) Notes.update(this, listening);
        shown = listening;
        alarms.cancel(alarm);
        ZonedDateTime next = cfg.nextChange(ZonedDateTime.now());
        if (next != null) {
            alarms.set(AlarmManager.RTC_WAKEUP, next.toInstant().toEpochMilli(), "careloop:watch-hours", alarm, handler);
        }
    }

    private void startListening(WatchConfig cfg, String json) {
        Sensor s = sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER, true);
        if (s == null) {
            s = sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
            wakeLock.acquire(WAKE_LOCK_MS);
        }
        if (s == null) {
            Log.w(MainActivity.TAG, "no accelerometer");
            return;
        }
        builder = new ChunkBuilder(cfg, this::chunk);
        bootMs = System.currentTimeMillis() - SystemClock.elapsedRealtimeNanos() / 1e6;
        sensors.registerListener(listener, s, 1_000_000 / cfg.rateHz, MAX_LATENCY_US, handler);
        listeningWith = json;
        Log.i(MainActivity.TAG, "recording at " + cfg.rateHz + " Hz" + (s.isWakeUpSensor() ? "" : " with a wake lock"));
    }

    private void stopListening() {
        if (listeningWith == null) return;
        sensors.unregisterListener(listener);
        if (builder != null) builder.flush();
        builder = null;
        if (wakeLock.isHeld()) wakeLock.release();
        listeningWith = null;
    }

    /** From the builder, on the recorder thread: seal and send it on the io thread, and look at the hours again. */
    private void chunk(AccelChunk c) {
        if (io.isShutdown()) return;
        io.execute(() -> {
            try {
                ChunkQueue.add(this, c);
            } catch (IOException e) {
                Log.w(MainActivity.TAG, "chunk not queued: " + e.getClass().getSimpleName());
            }
            Sender.pump(this);
        });
        handler.post(this::check);
    }
}
