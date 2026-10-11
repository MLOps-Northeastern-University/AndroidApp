package com.careloop.patient;

import android.content.Context;
import android.content.SharedPreferences;

import com.careloop.patient.core.ReminderPlan;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Plain SharedPreferences for window dates and flags. WindowGuard reads these without the Keystore.
 * Health-related content lives encrypted in Room, never here.
 */
public final class Prefs {
    private static final String K_ENROLLMENT_ID = "enrollment_id";
    private static final String K_DISCHARGE_DATE = "discharge_date";
    private static final String K_WINDOW_DAYS = "window_days";
    private static final String K_ONBOARDING_DONE = "onboarding_done";
    private static final String K_SHRED_DONE = "shred_done";
    private static final String K_SHRED_REASON = "shred_reason";
    private static final String K_LAST_SYNC_MS = "last_sync_ms";
    private static final String K_LAST_SYNC_DATE = "last_sync_date";
    private static final String K_CHECKIN_PENDING = "checkin_pending";
    private static final String K_CHECKIN_REASON = "checkin_reason";
    private static final String K_LAST_CHECKIN_PROMPT_DATE = "last_checkin_prompt_date";
    private static final String K_LAST_NUDGE_DATE = "last_nudge_date";
    private static final String K_ENDING_NOTIFIED = "ending_notified";
    private static final String K_BACKGROUND_BLOCKED = "background_blocked";
    private static final String K_WEIGHT_UNIT = "weight_unit";
    private static final String K_VOICE_ENABLED = "voice_enabled";
    private static final String K_SLOT_TIME_PREFIX = "dose_time_";
    private static final String K_REVIEWED_AT = "reviewed_at";

    public static final String UNIT_LB = "lb";
    public static final String UNIT_KG = "kg";

    private static volatile Prefs instance;

    private final SharedPreferences sp;

    private Prefs(Context app) {
        this.sp = app.getSharedPreferences(Config.PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static Prefs get(Context ctx) {
        Prefs p = instance;
        if (p == null) {
            synchronized (Prefs.class) {
                p = instance;
                if (p == null) {
                    p = new Prefs(ctx.getApplicationContext());
                    instance = p;
                }
            }
        }
        return p;
    }

    private LocalDate getDate(String key) {
        String s = sp.getString(key, null);
        return s == null ? null : LocalDate.parse(s);
    }

    private void putDate(String key, LocalDate d) {
        sp.edit().putString(key, d == null ? null : d.toString()).apply();
    }

    public String getEnrollmentId() { return sp.getString(K_ENROLLMENT_ID, null); }
    public void setEnrollmentId(String v) { sp.edit().putString(K_ENROLLMENT_ID, v).apply(); }

    public LocalDate getDischargeDate() { return getDate(K_DISCHARGE_DATE); }
    public void setDischargeDate(LocalDate v) { putDate(K_DISCHARGE_DATE, v); }

    public int getWindowDays() { return sp.getInt(K_WINDOW_DAYS, 0); }
    public void setWindowDays(int v) { sp.edit().putInt(K_WINDOW_DAYS, v).apply(); }

    public boolean isOnboardingDone() { return sp.getBoolean(K_ONBOARDING_DONE, false); }
    public void setOnboardingDone(boolean v) { sp.edit().putBoolean(K_ONBOARDING_DONE, v).apply(); }

    public boolean isShredDone() { return sp.getBoolean(K_SHRED_DONE, false); }

    public String getShredReason() { return sp.getString(K_SHRED_REASON, null); }

    public long getLastSyncMs() { return sp.getLong(K_LAST_SYNC_MS, 0L); }
    public void setLastSyncMs(long v) { sp.edit().putLong(K_LAST_SYNC_MS, v).apply(); }

    public LocalDate getLastSyncDate() { return getDate(K_LAST_SYNC_DATE); }
    public void setLastSyncDate(LocalDate v) { putDate(K_LAST_SYNC_DATE, v); }

    public boolean isCheckInPending() { return sp.getBoolean(K_CHECKIN_PENDING, false); }
    public void setCheckInPending(boolean v) { sp.edit().putBoolean(K_CHECKIN_PENDING, v).apply(); }

    public String getCheckInReason() { return sp.getString(K_CHECKIN_REASON, null); }
    public void setCheckInReason(String v) { sp.edit().putString(K_CHECKIN_REASON, v).apply(); }

    public LocalDate getLastCheckInPromptDate() { return getDate(K_LAST_CHECKIN_PROMPT_DATE); }
    public void setLastCheckInPromptDate(LocalDate v) { putDate(K_LAST_CHECKIN_PROMPT_DATE, v); }

    public LocalDate getLastNudgeDate() { return getDate(K_LAST_NUDGE_DATE); }
    public void setLastNudgeDate(LocalDate v) { putDate(K_LAST_NUDGE_DATE, v); }

    public boolean isEndingNotified() { return sp.getBoolean(K_ENDING_NOTIFIED, false); }
    public void setEndingNotified(boolean v) { sp.edit().putBoolean(K_ENDING_NOTIFIED, v).apply(); }

    public boolean isBackgroundBlocked() { return sp.getBoolean(K_BACKGROUND_BLOCKED, false); }
    public void setBackgroundBlocked(boolean v) { sp.edit().putBoolean(K_BACKGROUND_BLOCKED, v).apply(); }

    /** "lb" or "kg". */
    public String getWeightUnit() { return sp.getString(K_WEIGHT_UNIT, UNIT_LB); }
    public void setWeightUnit(String v) { sp.edit().putString(K_WEIGHT_UNIT, UNIT_KG.equals(v) ? UNIT_KG : UNIT_LB).apply(); }

    public boolean isVoiceEnabled() { return sp.getBoolean(K_VOICE_ENABLED, true); }
    public void setVoiceEnabled(boolean v) { sp.edit().putBoolean(K_VOICE_ENABLED, v).apply(); }

    private static LocalTime defaultSlotTime(String slot) {
        if (ReminderPlan.MIDDAY.equals(slot)) return LocalTime.of(12, 0);
        if (ReminderPlan.EVENING.equals(slot)) return LocalTime.of(18, 0);
        if (ReminderPlan.BEDTIME.equals(slot)) return LocalTime.of(21, 30);
        return LocalTime.of(8, 0);
    }

    public LocalTime getSlotTime(String slot) {
        String s = sp.getString(K_SLOT_TIME_PREFIX + slot.toLowerCase(Locale.ROOT), null);
        return s == null ? defaultSlotTime(slot) : LocalTime.parse(s);
    }

    public void setSlotTime(String slot, LocalTime t) {
        sp.edit().putString(K_SLOT_TIME_PREFIX + slot.toLowerCase(Locale.ROOT), t.toString()).apply();
    }

    public Map<String, LocalTime> getSlotTimes() {
        Map<String, LocalTime> out = new LinkedHashMap<>();
        for (String slot : ReminderPlan.SLOTS) out.put(slot, getSlotTime(slot));
        return out;
    }

    /** ISO offset date-time of the last clinician review, or null. */
    public String getReviewedAt() { return sp.getString(K_REVIEWED_AT, null); }
    public void setReviewedAt(String v) { sp.edit().putString(K_REVIEWED_AT, v).apply(); }

    public boolean hasEnrollment() {
        return getEnrollmentId() != null && getDischargeDate() != null && getWindowDays() > 0;
    }

    /** Synchronous on purpose: the shred must be on disk before the process can die. */
    public void clearAllAndMarkShredded(String reason) {
        sp.edit().clear().putBoolean(K_SHRED_DONE, true).putString(K_SHRED_REASON, reason).commit();
    }
}
