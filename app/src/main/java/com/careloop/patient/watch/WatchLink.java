package com.careloop.patient.watch;

import android.content.Context;
import android.util.Log;

import com.careloop.patient.Config;
import com.careloop.patient.core.plan.CarePlan;
import com.careloop.patient.core.watch.DataLayer;
import com.google.android.gms.wearable.PutDataMapRequest;
import com.google.android.gms.wearable.Wearable;

import org.json.JSONException;

/**
 * What the phone tells the CareLoop app on the watch, over the Wearable Data Layer (the paired watch only; nothing
 * goes to a server here). One data item says whether to record and how (the plan's WatchConfig). Chunks come back
 * as data items under {@link #CHUNK_PREFIX}. The Data Layer keeps both until the other side is in reach, so this
 * works with the watch away. No health data goes to the watch.
 */
public final class WatchLink {
    public static final String CONFIG_PATH = DataLayer.CONFIG_PATH;
    public static final String CHUNK_PREFIX = DataLayer.CHUNK_PREFIX;
    public static final String KEY_ENABLED = DataLayer.KEY_ENABLED;
    public static final String KEY_CONFIG = DataLayer.KEY_CONFIG;
    public static final String KEY_WIPE = DataLayer.KEY_WIPE;
    public static final String KEY_CHUNK = DataLayer.KEY_CHUNK;

    private WatchLink() {}

    /** After enroll and each new plan. An unchanged item is not sent again. */
    public static void publish(Context ctx, CarePlan plan) {
        try {
            PutDataMapRequest r = PutDataMapRequest.create(CONFIG_PATH);
            r.getDataMap().putBoolean(KEY_ENABLED, plan.wantsWatch());
            r.getDataMap().putString(KEY_CONFIG, plan.settings.watch.toJson().toString());
            r.getDataMap().putBoolean(KEY_WIPE, false);
            put(ctx, r);
        } catch (JSONException e) {
            Log.w(Config.TAG, "watch config not sent: bad shape");
        }
    }

    /** At the end of monitoring: the watch stops and deletes what it holds, when it is next in reach. */
    public static void stop(Context ctx) {
        PutDataMapRequest r = PutDataMapRequest.create(CONFIG_PATH);
        r.getDataMap().putBoolean(KEY_ENABLED, false);
        r.getDataMap().putBoolean(KEY_WIPE, true);
        r.getDataMap().putLong("at", System.currentTimeMillis());   // a new item even if the last one also said stop
        put(ctx, r);
    }

    private static void put(Context ctx, PutDataMapRequest r) {
        try {
            Wearable.getDataClient(ctx.getApplicationContext()).putDataItem(r.asPutDataRequest().setUrgent())
                    .addOnFailureListener(e -> Log.w(Config.TAG, "watch link failed: " + e.getClass().getSimpleName()));
        } catch (RuntimeException e) {
            Log.w(Config.TAG, "watch link failed: " + e.getClass().getSimpleName());   // no Play services, or no watch
        }
    }
}
