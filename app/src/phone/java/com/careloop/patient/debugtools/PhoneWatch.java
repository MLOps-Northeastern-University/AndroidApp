package com.careloop.patient.debugtools;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.hardware.Sensor;
import android.hardware.SensorManager;
import android.net.Uri;
import android.os.PowerManager;
import android.provider.Settings;

import com.careloop.patient.core.watch.WatchConfig;

import com.careloop.patient.Prefs;
import com.careloop.patient.core.plan.CarePlan;
import com.careloop.patient.data.LocalStore;

/**
 * Debug and staging builds only: "Use this phone as the watch", for a demo without a Wear OS watch. While it is on, the phone
 * records its own accelerometer the way the watch app does (PhoneWatchService): the plan's rate and hours, the same
 * ChunkBuilder, chunks saved through WatchChunks as if the watch had sent them. Strap the phone to the wrist: the
 * model learned from wrist movement, and a phone in a pocket moves differently. For a test patient only: the server
 * scores this as wrist data. One debug switch: record now (ignore the plan's hours).
 */
public final class PhoneWatch {
    private static final String FILE = "careloop_debug";
    private static final String K_ON = "phone_as_watch";
    private static final String K_NOW = "phone_record_now";
    private static final String K_CHUNK = "phone_chunk_minutes";      // 0: the plan's chunk length
    private static final String K_SENT = "phone_chunks_sent";
    private static final String K_LAST = "phone_last_chunk_ms";

    /** Live: a chunk every minute, for a demo where the timeline moves as you watch. */
    public static final int LIVE_CHUNK_MINUTES = 1;

    private PhoneWatch() {}

    /** The phone has an accelerometer to record with. */
    public static boolean isAvailable(Context ctx) {
        SensorManager sm = ctx.getSystemService(SensorManager.class);
        return sm != null && sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) != null;
    }

    public static boolean isOn(Context ctx) { return prefs(ctx).getBoolean(K_ON, false); }

    /** Record whatever the hour, for a test (the enrollment and the plan must still use the watch). */
    public static boolean isRecordNow(Context ctx) { return prefs(ctx).getBoolean(K_NOW, false); }

    public static String setRecordNow(Context ctx, boolean on) {
        prefs(ctx).edit().putBoolean(K_NOW, on).commit();
        return poke(ctx);
    }

    /** The phone tools screen (switches, orientation check, movement demo). */
    public static void open(Context ctx) {
        ctx.startActivity(new Intent(ctx, PhoneToolsActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    /**
     * Off the main thread: turn it on or off, then start or stop the recorder. Turning it on stops a demo patient
     * replay (one watch at a time). Returns why it didn't start, or what it stopped, or null.
     */
    public static String set(Context ctx, boolean on) {
        String stopped = null;
        String replaying = on ? DemoReplay.replayingId(ctx) : null;
        if (replaying != null) {
            DemoReplay.stop(ctx);
            stopped = "The live replay of " + replaying + " stopped: this phone is the watch now (one at a time).";
        }
        prefs(ctx).edit().putBoolean(K_ON, on).commit();
        String problem = poke(ctx);
        return problem != null ? problem : stopped;
    }

    /** Off the main thread: starts or stops the recorder to match the switch and the plan. Returns why not, or null. */
    public static String poke(Context ctx) {
        Context app = ctx.getApplicationContext();
        Intent i = new Intent(app, PhoneWatchService.class);
        if (!shouldRecord(app)) {
            app.stopService(i);
            return isOn(app) ? "Enroll with a plan that records the watch first (DEMO-PARK)." : null;
        }
        try {
            app.startForegroundService(i);
            return null;
        } catch (IllegalStateException e) {
            // Android doesn't let a background app start it (ForegroundServiceStartNotAllowedException).
            return "Open CareLoop to start recording.";
        }
    }

    /**
     * Android's battery saver may stop a recorder running in the background (some phones, such as OnePlus and Xiaomi,
     * very soon). Exempted, it keeps recording with the screen off.
     */
    public static boolean isBackgroundAllowed(Context ctx) {
        PowerManager pm = ctx.getSystemService(PowerManager.class);
        return pm != null && pm.isIgnoringBatteryOptimizations(ctx.getPackageName());
    }

    /** Asks Android to let the app run in the background (the system's own dialog). */
    public static void askBackgroundAllowed(Context ctx) {
        Intent i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Uri.parse("package:" + ctx.getPackageName())).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            ctx.startActivity(i);
        } catch (android.content.ActivityNotFoundException e) {
            ctx.startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        }
    }

    /** The chunk length the phone uses: Live's 1 minute when chosen, else the plan's (10 minutes by default). */
    public static int chunkMinutes(Context ctx, WatchConfig plan) {
        int m = prefs(ctx).getInt(K_CHUNK, 0);
        return m >= 1 && m <= 60 ? m : plan.chunkMinutes;
    }

    public static boolean isLive(Context ctx) { return prefs(ctx).getInt(K_CHUNK, 0) == LIVE_CHUNK_MINUTES; }

    /** Live (1-minute chunks) or the plan's chunk length; restarts the recorder with it. Off the main thread. */
    public static String setLive(Context ctx, boolean live) {
        prefs(ctx).edit().putInt(K_CHUNK, live ? LIVE_CHUNK_MINUTES : 0).commit();
        return poke(ctx);
    }

    /** The plan's watch settings with the phone's chunk length. */
    static WatchConfig config(Context ctx, WatchConfig plan) {
        int m = chunkMinutes(ctx, plan);
        return m == plan.chunkMinutes ? plan : new WatchConfig(plan.rateHz, m, plan.from, plan.to, plan.wrist);
    }

    /** A chunk was saved for sending: counted, for the status line. */
    static void chunkSaved(Context ctx, long atMs) {
        SharedPreferences p = prefs(ctx);
        p.edit().putInt(K_SENT, p.getInt(K_SENT, 0) + 1).putLong(K_LAST, atMs).apply();
        com.careloop.patient.CareLoopApp.notifyChanged();   // Demo tools shows it
    }

    /**
     * Why it isn't recording right now although it's on: outside the plan's hours, as
     * "Paused: outside the recording hours (06:00 to 23:00)". Null when it is recording, or is off.
     */
    public static String pausedReason(Context ctx) {
        Context app = ctx.getApplicationContext();
        if (!isOn(app) || isRecordNow(app)) return null;
        CarePlan plan = LocalStore.get(app).carePlan();
        if (plan == null || !plan.wantsWatch()) return null;
        WatchConfig w = plan.settings.watch;
        if (w.recordsAt(java.time.LocalTime.now())) return null;
        return "Paused: outside the recording hours (" + w.from + " to " + w.to
                + "). Turn on Record at any hour to keep going.";
    }

    /** When the last recording was handed over for sending (epoch ms), or 0 before the first. */
    public static long lastSentMs(Context ctx) { return prefs(ctx).getLong(K_LAST, 0); }

    /** "Sent 12 times, last at 2:05 pm.", or null before the first. */
    public static String status(Context ctx) {
        SharedPreferences p = prefs(ctx);
        int n = p.getInt(K_SENT, 0);
        long last = p.getLong(K_LAST, 0);
        if (n == 0 || last == 0) return null;
        String at = com.careloop.patient.ui.Format.time(java.time.Instant.ofEpochMilli(last)
                .atZone(java.time.ZoneId.systemDefault()).toLocalTime());
        return "Sent " + n + (n == 1 ? " time" : " times") + ", last at " + at + ".";
    }

    /** On while the switch is on, the patient is enrolled and monitored, and the plan records the watch. */
    static boolean shouldRecord(Context app) {
        if (!isOn(app)) return false;
        Prefs p = Prefs.get(app);
        if (!p.isEnrolled() || p.isEnded()) return false;
        CarePlan plan = LocalStore.get(app).carePlan();
        return plan != null && plan.wantsWatch();
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }
}
