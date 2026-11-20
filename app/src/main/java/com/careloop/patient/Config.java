package com.careloop.patient;

/** Fixed names and numbers. Anything the care team decides comes from the care plan instead. */
public final class Config {
    private Config() {}

    public static final String TAG = "CareLoop";
    public static final String DB_NAME = "careloop.db";
    public static final String PREFS_NAME = "careloop";
    public static final String VAULT_KEY_ALIAS = "careloop_vault_v1";
    public static final String STOP_KEY_ALIAS = "careloop_stop_v1";

    // Background work
    public static final String WORK_TAG = "careloop";
    public static final String WORK_PERIODIC_SYNC = "careloop_periodic_sync";
    public static final String WORK_LOCAL_RUN = "careloop_local_run";
    public static final String WORK_SYNC_NOW = "careloop_sync_now";
    public static final String WORK_SEND_WHEN_ONLINE = "careloop_send_when_online";
    public static final String WORK_STOP_RETRY = "careloop_stop_retry";
    public static final long BACKOFF_SECONDS = 30;

    // Health Connect: re-read this far back each sync; client ids make it safe.
    public static final int REREAD_DAYS = 2;
    // Readings kept on the phone (sealed) for the model's inputs, the safety rules, and the Today summaries,
    // which compare with the patient's usual over the 7 days before.
    public static final int LOCAL_READING_DAYS = 8;
    // A sync started when the app opens is skipped if the last one was this recent.
    public static final long OPEN_SYNC_MIN_INTERVAL_MS = 2L * 60L * 1000L;
    // While the Messages screen is open it asks for new messages this often (the Backend sends no push).
    public static final long MESSAGES_REFRESH_MS = 10L * 1000L;

    // Intents
    public static final String EXTRA_OPEN = "open";
    public static final String OPEN_TODAY = "today";
    public static final String OPEN_CHECKIN = "checkin";
    public static final String OPEN_MEDICINES = "medicines";
    public static final String OPEN_MEDICINES_CHANGED = "medicines_changed";
    public static final String OPEN_MESSAGES = "messages";
    public static final String OPEN_CARE = "care";
    public static final String OPEN_LABS = "labs";
    public static final String OPEN_REQUESTS = "requests";
    public static final String OPEN_HELP = "help";
    public static final String EXTRA_RULE_ID = "rule_id";
    /** The movement check-in, over the screen that is open. Its extras: the hour asked about, the first answer, why. */
    public static final String OPEN_QUICK = "quick_checkin";
    public static final String EXTRA_QUICK_HOUR = "quick_hour_ms";
    public static final String EXTRA_QUICK_MOVE = "quick_move";
    public static final String EXTRA_QUICK_TRIGGER = "quick_trigger";

    // Notification channels and ids
    public static final String CH_DOSES = "doses";
    public static final String CH_CHECKIN = "checkin";
    public static final String CH_MESSAGES = "messages";
    public static final String CH_APPOINTMENTS = "appointments";
    public static final String CH_HELP = "help";
    public static final String CH_NUDGES = "nudges";
    public static final int NOTIF_CHECKIN = 1001;
    public static final int NOTIF_MEDICINES_CHANGED = 1002;
    public static final int NOTIF_LAB = 1003;
    public static final int NOTIF_SAFETY = 1004;
    public static final int NOTIF_NUDGE = 1005;
    public static final int NOTIF_QUICK = 1006;
    public static final int NOTIF_DOSE_BASE = 2000;          // + a slot handed out in turn
    public static final int NOTIF_MESSAGE_BASE = 4000;       // + hash bucket
    public static final int NOTIF_REQUEST_BASE = 5000;       // + hash bucket
    public static final int NOTIF_APPOINTMENT_BASE = 6000;   // + hash bucket
}
