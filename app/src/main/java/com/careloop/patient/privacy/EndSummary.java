package com.careloop.patient.privacy;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import com.careloop.patient.Config;
import com.careloop.patient.Prefs;
import com.careloop.patient.core.dose.Dose;
import com.careloop.patient.core.plan.CarePlan;
import com.careloop.patient.data.LocalStore;
import com.careloop.patient.watch.WatchChunks;

import org.json.JSONException;
import org.json.JSONObject;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/**
 * A few totals kept after monitoring ends, so the patient can look back at what they shared: the dates, the care team,
 * doses marked, wear time, messages, and the last sync. Counts only, no readings, movement, or message text; saved in
 * its own preferences file, outside the vault, just before Cleanup deletes everything else. A new enrollment deletes it,
 * and so does uninstalling the app.
 */
public final class EndSummary {
    private static final String FILE = "careloop_end_summary";
    private static final String K_JSON = "summary";

    private EndSummary() {}

    /** Blocking, before the vault key is destroyed. Never throws: a failed summary must not stop the clean-up. */
    static void capture(Context app) {
        try {
            Prefs prefs = Prefs.get(app);
            LocalStore store = LocalStore.get(app);
            LocalDate start = prefs.monitoringStart(), planEnd = prefs.monitoringEnd();
            if (start == null) return;
            LocalDate today = LocalDate.now();
            LocalDate last = planEnd != null && planEnd.isBefore(today) ? planEnd : today;
            ZoneId zone = ZoneId.systemDefault();

            int taken = 0, skipped = 0, missed = 0;
            for (LocalStore.DoseEntry d : store.doses(start.atStartOfDay(zone).toInstant(), Instant.now())) {
                if (Dose.TAKEN.equals(d.status)) taken++;
                else if (Dose.SKIPPED.equals(d.status)) skipped++;
                else if (Dose.MISSED.equals(d.status)) missed++;
            }
            int wornMinutes = 0, wornDays = 0;
            for (LocalDate day = start; !day.isAfter(last); day = day.plusDays(1)) {
                int m = WatchChunks.wornMinutesOn(app, day);
                wornMinutes += m;
                if (m > 0) wornDays++;
            }
            CarePlan plan = store.carePlan();
            JSONObject o = new JSONObject()
                    .put("start", start.toString())
                    .put("end", last.toString())
                    .put("ended_at", Instant.now().toString())
                    .put("days", start.until(last).getDays() + 1)
                    .put("doctor", plan != null && plan.careTeam != null ? plan.careTeam.doctor : JSONObject.NULL)
                    .put("hospital", plan != null && plan.careTeam != null ? plan.careTeam.hospital : JSONObject.NULL)
                    .put("doses_taken", taken)
                    .put("doses_skipped", skipped)
                    .put("doses_missed", missed)
                    .put("worn_minutes", wornMinutes)
                    .put("worn_days", wornDays)
                    .put("messages", store.messages().size())
                    .put("last_sync_ms", prefs.lastSyncMs());
            sp(app).edit().putString(K_JSON, o.toString()).commit();
        } catch (RuntimeException | JSONException e) {
            Log.w(Config.TAG, "end summary not saved");
        }
    }

    /** The saved summary, or null when there is none. */
    public static JSONObject read(Context ctx) {
        String s = sp(ctx).getString(K_JSON, null);
        if (s == null) return null;
        try {
            return new JSONObject(s);
        } catch (JSONException e) {
            return null;
        }
    }

    /** A new enrollment starts without the last one's summary. */
    public static void clear(Context ctx) {
        sp(ctx).edit().clear().apply();
    }

    private static SharedPreferences sp(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }
}
