package com.careloop.patient.debugtools;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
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

import com.careloop.patient.MainActivity;
import com.careloop.patient.R;
import com.careloop.patient.core.plan.CarePlan;
import com.careloop.patient.core.watch.AccelChunk;
import com.careloop.patient.core.watch.ChunkBuilder;
import com.careloop.patient.core.watch.WatchConfig;
import com.careloop.patient.data.LocalStore;
import com.careloop.patient.sync.WorkScheduler;
import com.careloop.patient.watch.WatchChunks;

import java.io.IOException;
import java.time.Duration;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Debug builds only: the watch app's recorder (wear/.../RecorderService) running on the phone, for PhoneWatch. The
 * plan's rate, hours and chunk length; the wake-up accelerometer when the phone has one (events batched in the sensor
 * hub), else a partial wake lock while recording. A foreground service of the health type with its notification, so
 * it is always visible that the phone is recording. Each chunk is saved through WatchChunks, as a chunk from the
 * watch is, and a sync is asked for, so the server's model and Careportal's timeline get it within minutes.
 */
public final class PhoneWatchService extends Service {
    private static final String TAG = "CareLoopPhoneWatch";
    private static final String CHANNEL = "phone_as_watch";
    private static final int NOTE_ID = 7301;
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
    private Boolean shown;          // what the notification says now: recording or waiting
    private volatile boolean destroyed;

    private final AlarmManager.OnAlarmListener alarm = this::check;

    private final SensorEventListener listener = new SensorEventListener() {
        @Override public void onSensorChanged(SensorEvent e) {
            if (builder != null) builder.add(bootMs + e.timestamp / 1e6, e.values[0], e.values[1], e.values[2]);
        }
        @Override public void onAccuracyChanged(Sensor s, int accuracy) {}
    };

    @Override
    public void onCreate() {
        super.onCreate();
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL,
                getString(R.string.debug_phone_watch_channel), NotificationManager.IMPORTANCE_LOW));
        startForeground(NOTE_ID, note(false), ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH);
        sensors = getSystemService(SensorManager.class);
        alarms = getSystemService(AlarmManager.class);
        wakeLock = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "careloop:phone-watch");
        wakeLock.setReferenceCounted(false);
        io = Executors.newSingleThreadExecutor();
        thread = new HandlerThread("careloop-phone-watch");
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
            stopListening();   // saves the part of a chunk recorded so far
            io.shutdown();
        });
        thread.quitSafely();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }

    /** On the recorder thread: listen or not, for the plan's hours and config, and set the alarm for the next change. */
    private void check() {
        if (destroyed) return;
        if (!PhoneWatch.shouldRecord(this)) {
            stopListening();
            stopSelf();
            return;
        }
        CarePlan plan = LocalStore.get(this).carePlan();
        WatchConfig cfg = plan.settings.watch;
        String key = key(cfg);
        boolean inHours = cfg.recordsAt(LocalTime.now());
        if (listeningWith != null && (!inHours || !listeningWith.equals(key))) stopListening();
        if (inHours && listeningWith == null) startListening(cfg, key);
        boolean listening = listeningWith != null;
        if (shown == null || shown != listening) {
            getSystemService(NotificationManager.class).notify(NOTE_ID, note(listening));
        }
        shown = listening;
        alarms.cancel(alarm);
        ZonedDateTime next = cfg.nextChange(ZonedDateTime.now());
        if (next != null) {
            alarms.set(AlarmManager.RTC_WAKEUP, next.toInstant().toEpochMilli(), "careloop:phone-watch-hours", alarm, handler);
        }
    }

    private void startListening(WatchConfig cfg, String key) {
        Sensor s = sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER, true);
        if (s == null) {
            s = sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
            wakeLock.acquire(WAKE_LOCK_MS);
        }
        if (s == null) {
            Log.w(TAG, "no accelerometer");
            return;
        }
        builder = new ChunkBuilder(cfg, this::chunk);
        bootMs = System.currentTimeMillis() - SystemClock.elapsedRealtimeNanos() / 1e6;
        sensors.registerListener(listener, s, 1_000_000 / cfg.rateHz, MAX_LATENCY_US, handler);
        listeningWith = key;
        Log.i(TAG, "recording at " + cfg.rateHz + " Hz" + (s.isWakeUpSensor() ? "" : " with a wake lock"));
    }

    private void stopListening() {
        if (listeningWith == null) return;
        sensors.unregisterListener(listener);
        if (builder != null) builder.flush();
        builder = null;
        if (wakeLock.isHeld()) wakeLock.release();
        listeningWith = null;
    }

    /** From the builder, on the recorder thread: save it as a watch chunk on the io thread, then ask for a sync. */
    private void chunk(AccelChunk c) {
        if (io.isShutdown()) return;
        io.execute(() -> {
            try {
                WatchChunks.save(this, c.encode());
                WorkScheduler.syncNow(this, WorkScheduler.REASON_ACTION, false, false);
            } catch (IOException e) {
                Log.w(TAG, "chunk not saved: " + e.getClass().getSimpleName());
            }
        });
        handler.post(this::check);
    }

    /** Recording now, or waiting for the plan's hours. Tapping it opens the app. */
    private Notification note(boolean recording) {
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_careloop)
                .setContentTitle(getString(R.string.debug_phone_watch_note_title))
                .setContentText(getString(recording ? R.string.debug_phone_watch_note_on : R.string.debug_phone_watch_note_waiting))
                .setContentIntent(open)
                .setOngoing(true)
                .build();
    }

    /** What the sensor was started with, so a plan change (rate, chunk, hours) restarts it. */
    private static String key(WatchConfig c) {
        return c.rateHz + "/" + c.chunkMinutes + "/" + c.from + "-" + c.to;
    }
}
