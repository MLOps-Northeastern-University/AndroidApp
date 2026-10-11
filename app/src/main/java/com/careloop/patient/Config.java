package com.careloop.patient;

public final class Config {
    private Config() {}

    public static final String TAG = "CareLoop";
    public static final String DB_NAME = "careloop.db";
    public static final String PREFS_NAME = "careloop";
    public static final String VAULT_KEY_ALIAS = "careloop_vault_v1";

    public static final String WORK_TAG = "careloop";
    public static final String WORK_HOURLY = "careloop_hourly_sync";
    public static final String WORK_EVENING = "careloop_evening_nudge";
    public static final String WORK_UPLOAD = "careloop_upload";
    public static final String WORK_SHRED = "careloop_shred";

    public static final int EVENING_NUDGE_HOUR = 17;
    public static final int EVENING_NUDGE_MINUTE = 30;
    public static final int SHRED_HOUR = 0;
    public static final int SHRED_MINUTE = 5;
    public static final int MAX_BACKFILL_DAYS = 30;
    public static final int RULE_LOOKBACK_DAYS = 7;
    public static final long FOREGROUND_SYNC_MIN_INTERVAL_MS = 15L * 60L * 1000L;
    public static final int ENDING_NOTICE_DAYS = 3;

    public static final String EXTRA_OPEN = "open";
    public static final String OPEN_CHECKIN = "checkin";
    public static final String OPEN_TODAY = "today";

    public static final String REASON_WINDOW_ENDED = "WINDOW_ENDED";
    public static final String REASON_STOPPED = "STOPPED_BY_PATIENT";

    public static final String CH_CHECKIN = "checkin";
    public static final String CH_NUDGES = "nudges";
    public static final String CH_STATUS = "status";
    public static final int NOTIF_CHECKIN = 1001;
    public static final int NOTIF_NUDGE = 1002;
    public static final int NOTIF_ENDING = 1003;

    public static final String DEMO_CODE = "DEMO-HK";

    public static final String CH_MEDS = "meds";
    public static final String CH_VISITS = "visits";
    public static final int NOTIF_MEDS_BASE = 1100;    // + slot index
    public static final int NOTIF_VISIT_BASE = 1200;   // + appointment index
    public static final int ALARM_DOSE_BASE = 2000;    // + dayOffset * 10 + slot index
    public static final int ALARM_VISIT_BASE = 3000;   // + appointment index * 2 + (0 day-before | 1 two-hours)
    public static final long REMINDER_WINDOW_MS = 15L * 60L * 1000L;
    public static final int MAX_APPOINTMENT_ALARMS = 10;
    public static final String MANUAL_SOURCE = "manual";
    public static final String OPEN_CARE = "care";
    public static final String ACTION_DOSE_REMINDER = "com.careloop.patient.DOSE_REMINDER";
    public static final String ACTION_VISIT_REMINDER = "com.careloop.patient.VISIT_REMINDER";
    public static final String ACTION_DOSE_TAKEN = "com.careloop.patient.DOSE_TAKEN";
}
