package com.careloop.patient;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;

import java.time.LocalDate;
import java.time.LocalTime;

/**
 * Plain SharedPreferences for flags and dates only: the monitoring window (so the phone can end it
 * without the Keystore), onboarding state, and the patient's own settings. No health values, names,
 * or tokens are stored here; those are encrypted (TokenStore, LocalStore).
 */
public final class Prefs {
    private static final String K_ENROLLED = "enrolled";
    private static final String K_START = "monitoring_start";
    private static final String K_END = "monitoring_end";
    private static final String K_ONBOARDING_DONE = "onboarding_done";
    private static final String K_ENDED = "ended";
    private static final String K_ENDED_REASON = "ended_reason";
    private static final String K_LAST_SYNC_MS = "last_sync_ms";
    private static final String K_LAST_SYNC_OK = "last_sync_ok";
    private static final String K_WEIGHT_UNIT = "weight_unit";
    private static final String K_REMINDER_PREFIX = "reminder_";
    private static final String K_CHECKIN_TRIGGER = "checkin_trigger";
    private static final String K_CHECKIN_DONE_DATE = "checkin_done_date";
    private static final String K_MEDS_CHANGED_FROM = "meds_changed_from";
    private static final String K_LAST_NUDGE_MS = "last_nudge_ms";
    private static final String K_SYNC_INTERVAL = "sync_interval_minutes";

    public static final String UNIT_LB = "lb";
    public static final String UNIT_KG = "kg";

    public static final String ENDED_STOPPED = "stopped";       // the patient pressed Stop sharing
    public static final String ENDED_BY_CARE_TEAM = "ended";    // window ended, or the care team ended it
    public static final String ENDED_SIGNED_OUT = "signed_out"; // the token stopped working (401 UNAUTHORIZED)
    public static final String FORGOT_CODE = "forgot_code";     // "This is not my care team" during onboarding

    private static volatile Prefs instance;
    private final SharedPreferences sp;

    private Prefs(Context app) { sp = app.getSharedPreferences(Config.PREFS_NAME, Context.MODE_PRIVATE); }

    public static Prefs get(Context ctx) {
        Prefs p = instance;
        if (p == null) {
            synchronized (Prefs.class) {
                p = instance;
                if (p == null) instance = p = new Prefs(ctx.getApplicationContext());
            }
        }
        return p;
    }

    private LocalDate date(String k) {
        String s = sp.getString(k, null);
        return s == null ? null : LocalDate.parse(s);
    }

    public boolean isEnrolled() { return sp.getBoolean(K_ENROLLED, false) && monitoringStart() != null && monitoringEnd() != null; }

    public void setEnrolled(LocalDate start, LocalDate end) {
        sp.edit().putBoolean(K_ENROLLED, true).putString(K_START, start.toString()).putString(K_END, end.toString())
                .putBoolean(K_ENDED, false).remove(K_ENDED_REASON).apply();
    }

    /** The care plan can move the window; keep the plain copy in step. */
    public void setWindow(LocalDate start, LocalDate end) {
        sp.edit().putString(K_START, start.toString()).putString(K_END, end.toString()).apply();
    }

    public LocalDate monitoringStart() { return date(K_START); }
    public LocalDate monitoringEnd() { return date(K_END); }

    public boolean isOnboardingDone() { return sp.getBoolean(K_ONBOARDING_DONE, false); }
    public void setOnboardingDone(boolean v) { sp.edit().putBoolean(K_ONBOARDING_DONE, v).apply(); }

    public boolean isEnded() { return sp.getBoolean(K_ENDED, false); }
    public String endedReason() { return sp.getString(K_ENDED_REASON, null); }

    /** Wipes every key and keeps only the ended marker. commit(), not apply(): it must be on disk. */
    @SuppressLint("ApplySharedPref")
    public void clearAllAndMarkEnded(String reason) {
        sp.edit().clear().putBoolean(K_ENDED, true).putString(K_ENDED_REASON, reason).commit();
    }

    /** After a 401 UNAUTHORIZED, or a wrong code, the patient can enroll again from the start. */
    @SuppressLint("ApplySharedPref")
    public void clearForReenroll(String reason) {
        SharedPreferences.Editor e = sp.edit().clear();
        if (ENDED_SIGNED_OUT.equals(reason)) e.putString(K_ENDED_REASON, ENDED_SIGNED_OUT);
        e.commit();
    }

    public long lastSyncMs() { return sp.getLong(K_LAST_SYNC_MS, 0L); }
    public boolean lastSyncOk() { return sp.getBoolean(K_LAST_SYNC_OK, true); }
    public void setLastSync(long ms, boolean ok) { sp.edit().putLong(K_LAST_SYNC_MS, ms).putBoolean(K_LAST_SYNC_OK, ok).apply(); }

    public int syncIntervalMinutes() { return sp.getInt(K_SYNC_INTERVAL, 60); }
    public void setSyncIntervalMinutes(int m) { sp.edit().putInt(K_SYNC_INTERVAL, m).apply(); }

    public String weightUnit() { return sp.getString(K_WEIGHT_UNIT, UNIT_LB); }
    public void setWeightUnit(String v) { sp.edit().putString(K_WEIGHT_UNIT, UNIT_KG.equals(v) ? UNIT_KG : UNIT_LB).apply(); }

    /** The patient may move a reminder; the dose keeps its prescribed slot. Key: medicine id and prescribed time. */
    public LocalTime reminderTime(String medicineId, LocalTime prescribed) {
        String s = sp.getString(K_REMINDER_PREFIX + medicineId + "_" + prescribed, null);
        return s == null ? prescribed : LocalTime.parse(s);
    }

    public void setReminderTime(String medicineId, LocalTime prescribed, LocalTime reminder) {
        String k = K_REMINDER_PREFIX + medicineId + "_" + prescribed;
        if (reminder == null || reminder.equals(prescribed)) sp.edit().remove(k).apply();
        else sp.edit().putString(k, reminder.toString()).apply();
    }

    /** Null, or the trigger of a check-in that is waiting to be answered ("daily" or "care_team_request"). */
    public String pendingCheckInTrigger() { return sp.getString(K_CHECKIN_TRIGGER, null); }
    public void setPendingCheckInTrigger(String t) {
        if (t == null) sp.edit().remove(K_CHECKIN_TRIGGER).apply(); else sp.edit().putString(K_CHECKIN_TRIGGER, t).apply();
    }

    public LocalDate checkInDoneDate() { return date(K_CHECKIN_DONE_DATE); }
    public void setCheckInDoneDate(LocalDate d) { sp.edit().putString(K_CHECKIN_DONE_DATE, d.toString()).apply(); }

    /** The prescription version the patient last saw, while a "Your medicines changed" screen is waiting; else -1. */
    public int medicinesChangedFrom() { return sp.getInt(K_MEDS_CHANGED_FROM, -1); }
    public void setMedicinesChangedFrom(int v) { sp.edit().putInt(K_MEDS_CHANGED_FROM, v).apply(); }

    public long lastNudgeMs() { return sp.getLong(K_LAST_NUDGE_MS, 0L); }
    public void setLastNudgeMs(long v) { sp.edit().putLong(K_LAST_NUDGE_MS, v).apply(); }
}
