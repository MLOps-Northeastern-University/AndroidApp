package com.careloop.patient.debugtools;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import com.careloop.patient.BuildConfig;
import com.careloop.patient.Prefs;
import com.careloop.patient.data.LocalStore;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Debug and staging builds only: a demo patient replayed live as the watch. One of the COPS demo patients the model
 * never trained on is downloaded (ReplayDownloader) and played back at real speed by DemoReplayService: the
 * recording's first sample plays the moment Start is pressed, and everything after it (the wrist movement as watch
 * chunks, the diary's doses as taken doses, its hourly answers as quick check-ins) follows at its own distance from
 * that sample, at the phone's time now, so the Backend scores it live. At the end it plays again from the first
 * sample. The phone is one enrolled patient, so one replay at a time, and never with "Use this phone as the watch".
 * Test patient only.
 *
 * The state lives in prefs, so the service picks up where it was after a restart: the patient, the origin (the wall
 * time Start was pressed and the recording time of the first sample) and the loop length, how far the movement was
 * saved, and how far the doses and check-ins were sent.
 */
public final class DemoReplay {
    private static final String FILE = "careloop_debug";
    private static final String K_BASE = "replay_base_url";
    private static final String K_CHOSEN = "replay_chosen";
    private static final String K_ON = "replay_on";
    private static final String K_PATIENT = "replay_patient";
    private static final String K_ORIGIN_WALL = "replay_origin_wall_ms";   // when Start was pressed
    private static final String K_ORIGIN_REC = "replay_origin_rec_ms";     // the recording time of the first sample
    private static final String K_CYCLE = "replay_cycle_ms";               // one play of the recording
    private static final String K_SAVED_TO = "replay_saved_to_ms";         // movement saved as chunks up to here
    private static final String K_EVENTS_TO = "replay_events_to_ms";       // doses and check-ins sent up to here
    private static final String K_CHUNKS = "replay_chunks";
    private static final String K_DOSES = "replay_doses";
    private static final String K_DOSES_SKIPPED = "replay_doses_skipped";
    private static final String K_CHECKINS = "replay_checkins";
    private static final String K_NOTE = "replay_note";                    // why it stopped
    private static final String K_DAYS = "replay_days";                    // the recording's days, for Today
    private static final String K_TICK_MS = "replay_tick_ms";              // the service's last minute tick
    private static final String K_WORN = "replay_worn";                    // movement in the last tick: on the wrist
    private static final long CONNECTED_MS = 150_000;                      // a tick this recent: the "watch" is connected

    private static List<ReplayFormat.Patient> cached;
    private static long cachedStamp;

    private DemoReplay() {}

    static File dir(Context ctx) { return new File(ctx.getApplicationContext().getFilesDir(), "replay"); }

    public static String baseUrl(Context ctx) {
        String s = prefs(ctx).getString(K_BASE, null);
        return s == null || s.trim().isEmpty() ? BuildConfig.REPLAY_BASE_URL : s;
    }

    public static void setBaseUrl(Context ctx, String url) {
        String u = url == null ? "" : url.trim();
        prefs(ctx).edit().putString(K_BASE, u.isEmpty() || u.equals(BuildConfig.REPLAY_BASE_URL) ? null : u).apply();
    }

    public static String chosen(Context ctx) { return prefs(ctx).getString(K_CHOSEN, null); }

    public static void setChosen(Context ctx, String id) { prefs(ctx).edit().putString(K_CHOSEN, id).apply(); }

    /** The patients of the manifest downloaded last, or null. Off the main thread. */
    public static synchronized List<ReplayFormat.Patient> patients(Context ctx) {
        File f = new File(dir(ctx), ReplayDownloader.MANIFEST);
        long stamp = f.exists() ? f.lastModified() ^ f.length() : 0;
        if (cached == null || stamp != cachedStamp) {
            cached = stamp == 0 ? null : ReplayDownloader.cachedManifest(dir(ctx));
            cachedStamp = stamp;
        }
        return cached;
    }

    public static ReplayFormat.Patient patient(Context ctx, String id) {
        List<ReplayFormat.Patient> ps = patients(ctx);
        if (ps == null || id == null) return null;
        for (ReplayFormat.Patient p : ps) if (p.id.equals(id)) return p;
        return null;
    }

    public static boolean isOn(Context ctx) { return prefs(ctx).getBoolean(K_ON, false); }

    /** The patient being replayed now, or null. */
    public static String replayingId(Context ctx) { return isOn(ctx) ? patientId(ctx) : null; }

    /**
     * Off the main thread: starts replaying the chosen patient, its first sample now. A replay already running and
     * "Use this phone as the watch" stop first (one patient, one watch). Returns why it could not start, or null.
     */
    public static String start(Context ctx) {
        Context app = ctx.getApplicationContext();
        Prefs p = Prefs.get(app);
        if (!p.isEnrolled() || p.isEnded() || LocalStore.get(app).carePlan() == null) {
            return "Enroll with the demo patient's clinic code first.";
        }
        ReplayFormat.Patient patient = patient(app, chosen(app));
        if (patient == null) return "Load the list and choose a patient first.";
        if (!ReplayDownloader.isDownloaded(dir(app), patient)) return "Download " + patient.id + " first.";
        long first;
        try {
            first = ReplayFormat.firstSampleRec(patient, d -> spans(app, patient, d));
        } catch (IOException e) {
            return "A day file of " + patient.id + " is damaged. Delete its data and download it again.";
        }
        if (first < 0) return patient.id + " has no wrist movement to replay.";
        if (isOn(app)) stop(app);
        if (PhoneWatch.isOn(app)) PhoneWatch.set(app, false);
        long now = System.currentTimeMillis();
        ReplayFormat.Clock clock = ReplayFormat.Clock.live(patient, now, first, ZoneId.systemDefault());
        prefs(app).edit().putBoolean(K_ON, true).putString(K_PATIENT, patient.id)
                .putLong(K_ORIGIN_WALL, now).putLong(K_ORIGIN_REC, first).putLong(K_CYCLE, clock.cycleMs)
                .putInt(K_DAYS, patient.dayCount())
                .putLong(K_SAVED_TO, now).putLong(K_EVENTS_TO, now)
                .putInt(K_CHUNKS, 0).putInt(K_DOSES, 0).putInt(K_DOSES_SKIPPED, 0).putInt(K_CHECKINS, 0)
                .remove(K_NOTE).remove(K_TICK_MS).remove(K_WORN).commit();
        Feed.clear(app);
        String problem = poke(app);
        if (problem != null) {
            prefs(app).edit().putBoolean(K_ON, false).commit();
            return problem;
        }
        Feed.add(app, shifted(FeedLog.info(now, "Replay of " + patient.id + " started at its first sample"), clock));
        return null;
    }

    /**
     * Off the main thread: deletes one patient's downloaded files, stopping its replay first when it is the one
     * playing (and its replay state and feed when it was the last one replayed). Returns what happened, for a message.
     */
    public static String delete(Context ctx, String id) {
        Context app = ctx.getApplicationContext();
        ReplayFormat.Patient p = patient(app, id);
        if (p == null) return id + " is not in the list.";
        boolean stopped = ReplayStorage.mustStop(replayingId(app), id);
        if (stopped) stop(app);
        long freed = ReplayStorage.deletePatient(dir(app), p);
        if (id.equals(patientId(app))) {
            clearState(app);
            Feed.clear(app);
        }
        com.careloop.patient.CareLoopApp.notifyChanged();
        return (stopped ? "Stopped the replay. " : "") + "Deleted " + id + "'s data: " + ReplayStorage.size(freed) + " freed.";
    }

    /**
     * Off the main thread: stops any replay and deletes every demo file, the list and the feed, so demo mode ends.
     * What was sent to the Backend stays there.
     */
    public static String deleteAll(Context ctx) {
        Context app = ctx.getApplicationContext();
        boolean stopped = ReplayStorage.mustStop(replayingId(app), null);
        if (stopped) stop(app);
        long freed = ReplayStorage.deleteAll(dir(app));
        clearState(app);
        prefs(app).edit().remove(K_CHOSEN).commit();
        Feed.clear(app);
        synchronized (DemoReplay.class) {
            cached = null;
            cachedStamp = 0;
        }
        com.careloop.patient.CareLoopApp.notifyChanged();
        return (stopped ? "Stopped the replay. " : "") + "Deleted all demo data: " + ReplayStorage.size(freed) + " freed.";
    }

    /** Bytes the demo files take on the phone. Off the main thread. */
    public static long storageBytes(Context ctx) { return ReplayStorage.totalBytes(dir(ctx)); }

    public static long patientBytes(Context ctx, ReplayFormat.Patient p) { return ReplayStorage.patientBytes(dir(ctx), p); }

    public static boolean isDownloaded(Context ctx, ReplayFormat.Patient p) { return ReplayDownloader.isDownloaded(dir(ctx), p); }

    private static void clearState(Context app) {
        prefs(app).edit().remove(K_PATIENT).remove(K_ORIGIN_WALL).remove(K_ORIGIN_REC).remove(K_CYCLE).remove(K_DAYS)
                .remove(K_SAVED_TO).remove(K_EVENTS_TO).remove(K_CHUNKS).remove(K_DOSES).remove(K_DOSES_SKIPPED)
                .remove(K_CHECKINS).remove(K_NOTE).remove(K_TICK_MS).remove(K_WORN).commit();
    }

    /**
     * The clock of the recording now, from prefs only (the main thread may ask): "recording day 1 of 8, 16:42",
     * with "(loop 2)" once it plays again. Null when no replay runs.
     */
    public static String recordingNow(Context ctx) {
        if (!isOn(ctx)) return null;
        ReplayFormat.Clock c = clock(ctx, 0);
        if (c == null) return null;
        long now = System.currentTimeMillis();
        long rec = c.recAt(now);
        long loop = c.cycleAt(now);
        String time = com.careloop.patient.ui.Format.time(ReplayFormat.recordingTime(rec));
        return "Recording day " + (Math.floorDiv(rec, ReplayFormat.Clock.DAY_MS) + 1) + " of " + dayCount(ctx) + ", " + time
                + (loop > 0 ? " (loop " + (loop + 1) + ")" : "");
    }

    public static int dayCount(Context ctx) { return prefs(ctx).getInt(K_DAYS, 0); }

    /** The service ticked within the last few minutes: the stand-in watch is connected. */
    public static boolean isConnected(Context ctx) {
        return isOn(ctx) && System.currentTimeMillis() - prefs(ctx).getLong(K_TICK_MS, 0) < CONNECTED_MS;
    }

    /** The replayed wrist had movement at the last tick (else the watch is off the wrist, a gap in the file). */
    public static boolean isWorn(Context ctx) { return prefs(ctx).getBoolean(K_WORN, false); }

    static void ticked(Context ctx, boolean worn) {
        prefs(ctx).edit().putLong(K_TICK_MS, System.currentTimeMillis()).putBoolean(K_WORN, worn).apply();
    }

    /** Off the main thread: stops the replay; the movement of the chunk so far is sent. */
    public static void stop(Context ctx) {
        Context app = ctx.getApplicationContext();
        String id = patientId(app);
        if (isOn(app) && id != null) Feed.add(app, FeedLog.info(System.currentTimeMillis(), "Replay of " + id + " stopped"));
        off(app, "Stopped.");
        app.stopService(new Intent(app, DemoReplayService.class));
    }

    /** Off the main thread: starts the service when the replay is on (at the app's start too). Returns why not, or null. */
    public static String poke(Context ctx) {
        Context app = ctx.getApplicationContext();
        if (!isOn(app)) return null;
        try {
            app.startForegroundService(new Intent(app, DemoReplayService.class));
            return null;
        } catch (IllegalStateException e) {
            // Android doesn't let a background app start it (ForegroundServiceStartNotAllowedException).
            return "Open CareLoop to start the replay.";
        }
    }

    // ---- the service's state ----

    static String patientId(Context ctx) { return prefs(ctx).getString(K_PATIENT, null); }

    /** When Start was pressed (the first sample's wall time), or 0. */
    static long originWall(Context ctx) { return prefs(ctx).getLong(K_ORIGIN_WALL, 0); }

    /** The replay's clock for this patient, or null before a start. */
    static ReplayFormat.Clock clock(Context ctx, ReplayFormat.Patient p) { return clock(ctx, p.firstDay()); }

    private static ReplayFormat.Clock clock(Context ctx, int lowestDay) {
        SharedPreferences s = prefs(ctx);
        if (!s.contains(K_ORIGIN_WALL)) return null;
        return new ReplayFormat.Clock(lowestDay, s.getLong(K_ORIGIN_WALL, 0), s.getLong(K_ORIGIN_REC, 0),
                s.getLong(K_CYCLE, 0), ZoneId.systemDefault());
    }

    /** The event with the recording's clock beside the phone's, so the feed shows recording times. */
    static FeedLog.Event shifted(FeedLog.Event e, ReplayFormat.Clock c) {
        if (c != null) e.shiftMs = c.recAt(e.atMs) - e.atMs;
        return e;
    }

    private static final Map<String, List<long[]>> SPANS = new HashMap<>();

    /** When the watch was on in a day's file (read once per file, without keeping the samples), or null. */
    private static List<long[]> spans(Context app, ReplayFormat.Patient p, int day) throws IOException {
        ReplayFormat.DayFile f = p.day(day);
        if (f == null) return null;
        synchronized (SPANS) {
            List<long[]> known = SPANS.get(f.sha256);
            if (known != null) return known;
        }
        List<long[]> got;
        try (InputStream in = new FileInputStream(ReplayDownloader.localFile(dir(app), f))) {
            got = ReplayFormat.readSpans(in);
        }
        synchronized (SPANS) {
            SPANS.put(f.sha256, got);
        }
        return got;
    }

    static long savedTo(Context ctx) { return prefs(ctx).getLong(K_SAVED_TO, 0); }

    static long eventsTo(Context ctx) { return prefs(ctx).getLong(K_EVENTS_TO, 0); }

    static void setEventsTo(Context ctx, long ms) { prefs(ctx).edit().putLong(K_EVENTS_TO, ms).commit(); }

    static int chunks(Context ctx) { return prefs(ctx).getInt(K_CHUNKS, 0); }

    static int doses(Context ctx) { return prefs(ctx).getInt(K_DOSES, 0); }

    static int checkIns(Context ctx) { return prefs(ctx).getInt(K_CHECKINS, 0); }

    /** A chunk ending at endMs was saved for sending. */
    static void chunkSaved(Context ctx, long endMs) {
        SharedPreferences p = prefs(ctx);
        p.edit().putInt(K_CHUNKS, p.getInt(K_CHUNKS, 0) + 1).putLong(K_SAVED_TO, Math.max(endMs, p.getLong(K_SAVED_TO, 0))).commit();
        com.careloop.patient.CareLoopApp.notifyChanged();
    }

    static void doseSent(Context ctx, boolean matched) {
        SharedPreferences p = prefs(ctx);
        String k = matched ? K_DOSES : K_DOSES_SKIPPED;
        p.edit().putInt(k, p.getInt(k, 0) + 1).commit();
    }

    static void checkInSent(Context ctx) {
        SharedPreferences p = prefs(ctx);
        p.edit().putInt(K_CHECKINS, p.getInt(K_CHECKINS, 0) + 1).commit();
    }

    /** The replay is off, and why. */
    static void off(Context ctx, String note) {
        prefs(ctx).edit().putBoolean(K_ON, false).putString(K_NOTE, note).commit();
        com.careloop.patient.CareLoopApp.notifyChanged();
    }

    static String trim(double mg) {
        return mg == Math.rint(mg) ? Long.toString((long) mg) : String.format(java.util.Locale.US, "%.1f", mg);
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }
}
