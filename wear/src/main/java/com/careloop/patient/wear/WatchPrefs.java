package com.careloop.patient.wear;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;

import com.careloop.patient.core.watch.WatchConfig;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.HashSet;
import java.util.Set;

/**
 * What the watch keeps in plain preferences: what the phone said (whether to record, and how) and whether the
 * patient paused it. No health data. The phone's word arrives as the Data Layer config item.
 */
final class WatchPrefs {
    private static final String FILE = "careloop_watch";
    private static final String ENABLED = "enabled";
    private static final String CONFIG = "config";
    private static final String PAUSED = "paused";
    private static final String IN_FLIGHT = "in_flight";   // chunk names sent as items the phone has not taken yet

    private final SharedPreferences p;

    private WatchPrefs(SharedPreferences p) { this.p = p; }

    static WatchPrefs get(Context ctx) {
        return new WatchPrefs(ctx.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE));
    }

    boolean enabled() { return p.getBoolean(ENABLED, false); }

    boolean paused() { return p.getBoolean(PAUSED, false); }

    boolean shouldRecord() { return enabled() && !paused(); }

    /** The config as the phone sent it, to tell when it changed. */
    String configJson() { return p.getString(CONFIG, ""); }

    WatchConfig config() {
        String s = configJson();
        if (s.isEmpty()) return WatchConfig.DEFAULT;
        try {
            return WatchConfig.parse(new JSONObject(s));
        } catch (JSONException e) {
            return WatchConfig.DEFAULT;
        }
    }

    void setFromPhone(boolean enabled, String configJson) {
        p.edit().putBoolean(ENABLED, enabled).putString(CONFIG, configJson == null ? "" : configJson).apply();
    }

    void setPaused(boolean paused) { p.edit().putBoolean(PAUSED, paused).apply(); }

    Set<String> inFlight() { return new HashSet<>(p.getStringSet(IN_FLIGHT, new HashSet<>())); }

    void setInFlight(Set<String> names) { p.edit().putStringSet(IN_FLIGHT, new HashSet<>(names)).apply(); }

    /** At the end: commit, not apply, so a recorder about to save sees it at once. */
    @SuppressLint("ApplySharedPref")
    void clear() { p.edit().clear().commit(); }
}
