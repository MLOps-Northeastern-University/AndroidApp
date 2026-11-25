package com.careloop.patient.debugtools;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.hardware.Sensor;
import android.hardware.SensorManager;

import com.careloop.patient.Prefs;
import com.careloop.patient.core.plan.CarePlan;
import com.careloop.patient.data.LocalStore;

/**
 * Debug and staging builds only: "Use this phone as the watch", for a demo without a Wear OS watch. While it is on, the phone
 * records its own accelerometer the way the watch app does (PhoneWatchService): the plan's rate and hours, the same
 * ChunkBuilder, chunks saved through WatchChunks as if the watch had sent them. Strap the phone to the wrist: the
 * model learned from wrist movement, and a phone in a pocket moves differently. For a test patient only: the server
 * scores this as wrist data. Two debug switches: record now (ignore the plan's hours) and the orientation stopgap.
 */
public final class PhoneWatch {
    private static final String FILE = "careloop_debug";
    private static final String K_ON = "phone_as_watch";
    private static final String K_NOW = "phone_record_now";
    private static final String K_STOPGAP = "phone_orientation_stopgap";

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

    /** Adds {@link com.careloop.patient.core.watch.AxisRemap#STOPGAP_BIAS_X_G} to model X: raw gravity is altered. */
    public static boolean isStopgapOn(Context ctx) { return prefs(ctx).getBoolean(K_STOPGAP, false); }

    public static String setStopgap(Context ctx, boolean on) {
        prefs(ctx).edit().putBoolean(K_STOPGAP, on).commit();
        return poke(ctx);
    }

    /** The phone tools screen (switches, orientation check, movement demo). */
    public static void open(Context ctx) {
        ctx.startActivity(new Intent(ctx, PhoneToolsActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    /** Off the main thread: turn it on or off, then start or stop the recorder. Returns why it didn't start, or null. */
    public static String set(Context ctx, boolean on) {
        prefs(ctx).edit().putBoolean(K_ON, on).commit();
        return poke(ctx);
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
