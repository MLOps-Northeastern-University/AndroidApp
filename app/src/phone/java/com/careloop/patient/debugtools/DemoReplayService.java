package com.careloop.patient.debugtools;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.PowerManager;
import android.util.Log;

import com.careloop.patient.MainActivity;
import com.careloop.patient.Prefs;
import com.careloop.patient.R;
import com.careloop.patient.checkin.QuickCheckIns;
import com.careloop.patient.core.pack.Answers;
import com.careloop.patient.core.pack.CheckInResponse;
import com.careloop.patient.core.pack.QuickCheckIn;
import com.careloop.patient.core.plan.CarePlan;
import com.careloop.patient.core.plan.Medicine;
import com.careloop.patient.core.watch.AccelChunk;
import com.careloop.patient.core.watch.ChunkBuilder;
import com.careloop.patient.core.watch.WatchConfig;
import com.careloop.patient.data.LocalStore;
import com.careloop.patient.meds.Medicines;
import com.careloop.patient.sync.WorkScheduler;
import com.careloop.patient.watch.WatchChunks;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Debug and staging builds only: plays a downloaded demo patient back in real time, for DemoReplay. Each minute (and at
 * a restart) the samples whose mapped time has come since the last feed go through a ChunkBuilder with the care plan's
 * watch settings, as CopsStream's do, and each finished chunk is saved through WatchChunks and synced. A gap between
 * the file's segments is the watch not worn: nothing is sent for it, and the chunk before it ends when the gap starts
 * (as the watch's does at a gap over a second). The diary's doses are logged as taken at their times, matched to the
 * current prescription, and its hourly answers are sent as quick check-ins, without the safety rules. Only the current
 * day's file is held in memory. After the last day it stops by itself.
 *
 * A foreground service of the health type with its notification, like PhoneWatchService, and a partial wake lock, so
 * the minute ticks keep coming with the screen off. After a restart it carries on from the end of the last saved chunk,
 * so the movement of the hours it was not running is sent then, as a watch sends after being away from the phone.
 */
public final class DemoReplayService extends Service {
    private static final String TAG = "CareLoopReplay";
    private static final String CHANNEL = "demo_replay";
    private static final int NOTE_ID = 7302;
    private static final long WAKE_LOCK_MS = Duration.ofHours(25).toMillis();

    private HandlerThread thread;
    private Handler handler;
    private PowerManager.WakeLock wakeLock;
    private volatile boolean destroyed;

    // On the replay thread only
    private ReplayFormat.Patient patient;
    private ReplayFormat.Clock clock;
    private ChunkBuilder builder;
    private String builtWith;          // the config the builder uses
    private String startedWith;        // the patient and start the state belongs to
    private long fedTo;                // samples are fed up to here
    private double lastSampleMs = Double.NaN;
    private int loadedDay = Integer.MIN_VALUE;
    private List<ReplayFormat.Segment> loaded;

    private final Runnable tick = this::tick;

    @Override
    public void onCreate() {
        super.onCreate();
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Demo patient replay", NotificationManager.IMPORTANCE_LOW));
        startForeground(NOTE_ID, note("Replaying a demo patient", "Starting"), ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH);
        wakeLock = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "careloop:demo-replay");
        wakeLock.setReferenceCounted(false);
        thread = new HandlerThread("careloop-demo-replay");
        thread.start();
        handler = new Handler(thread.getLooper());
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        handler.removeCallbacks(tick);
        handler.post(tick);
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        destroyed = true;
        handler.removeCallbacks(tick);
        handler.post(() -> {
            if (builder != null) builder.flush();   // the chunk so far is sent
            builder = null;
            loaded = null;
            if (wakeLock.isHeld()) wakeLock.release();
        });
        thread.quitSafely();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }

    /** On the replay thread: feed what is due, send due doses and check-ins, and come back at the next minute. */
    private void tick() {
        if (destroyed) return;
        if (!DemoReplay.isOn(this)) {
            stopSelf();
            return;
        }
        Prefs prefs = Prefs.get(this);
        CarePlan plan = LocalStore.get(this).carePlan();
        if (!prefs.isEnrolled() || prefs.isEnded() || plan == null) {
            finish("Stopped: this phone is not enrolled.", false);
            return;
        }
        // A new start (another patient, or Start again) while this service ran: begin afresh.
        String startKey = DemoReplay.patientId(this) + "@" + DemoReplay.originWall(this);
        if (!startKey.equals(startedWith)) {
            if (builder != null) builder.flush();
            builder = null;
            patient = null;
            loaded = null;
            loadedDay = Integer.MIN_VALUE;
            startedWith = startKey;
        }
        if (patient == null) {
            patient = DemoReplay.patient(this, DemoReplay.patientId(this));
            clock = patient == null ? null : DemoReplay.clock(this, patient);
            if (clock == null) {
                finish(patient == null ? "Stopped: the patient is not in the downloaded list. Load the list and download again."
                        : "Stopped: this replay was started by an older version. Start it again.", false);
                return;
            }
        }
        wakeLock.acquire(WAKE_LOCK_MS);
        long now = System.currentTimeMillis();
        long end = clock.endMs(patient);
        long to = Math.min(now, end);

        WatchConfig base = plan.wantsWatch() ? plan.settings.watch : WatchConfig.DEFAULT;
        WatchConfig cfg = PhoneWatch.config(this, base);   // Live: 1-minute chunks
        String key = cfg.rateHz + "/" + cfg.chunkMinutes;
        if (builder != null && !key.equals(builtWith)) {
            builder.flush();
            builder = null;
        }
        if (builder == null) {
            builder = new ChunkBuilder(cfg, this::chunk);
            builtWith = key;
            fedTo = DemoReplay.savedTo(this) - 1;   // the samples of a chunk not saved yet are fed again
            lastSampleMs = Double.NaN;
        }
        long loopBefore = clock.cycleAt(Math.max(fedTo, DemoReplay.originWall(this)));
        try {
            if (to > fedTo) {
                ReplayFormat.samplesBetween(clock, fedTo, to, this::day, this::sample);
                fedTo = to;
            }
        } catch (IOException e) {
            Log.w(TAG, "day file not read: " + e.getClass().getSimpleName());
            finish("Stopped: a day file is missing or damaged. Download the patient again.", false);
            return;
        }
        // No sample for over a second: the watch is off the wrist, so the chunk so far ends here.
        boolean worn = !Double.isNaN(lastSampleMs) && lastSampleMs >= to - ChunkBuilder.MAX_GAP_MS;
        if (!worn) builder.flush();
        DemoReplay.ticked(this, worn);

        sendEvents(plan, DemoReplay.eventsTo(this), to);
        long loopNow = clock.cycleAt(to);
        if (loopNow > loopBefore) {
            Feed.add(this, DemoReplay.shifted(FeedLog.info(to,
                    "The recording's last day is over: its first day plays today (loop " + (loopNow + 1) + ")"), clock));
        }

        if (to >= end) {
            builder.flush();
            finish("Finished: replayed all " + patient.dayCount() + " days.", true);
            return;
        }
        String rec = DemoReplay.recordingNow(this);
        getSystemService(NotificationManager.class).notify(NOTE_ID, note(
                "Replaying demo patient " + patient.id + (rec == null ? "" : ", " + Character.toLowerCase(rec.charAt(0)) + rec.substring(1)),
                String.format(Locale.US, "Sent %d chunks, %d doses, %d check-ins", DemoReplay.chunks(this),
                        DemoReplay.doses(this), DemoReplay.checkIns(this))));
        com.careloop.patient.CareLoopApp.notifyChanged();
        long next = (System.currentTimeMillis() / 60_000L + 1) * 60_000L + 2_000L;
        handler.postDelayed(tick, Math.max(1_000L, next - System.currentTimeMillis()));
    }

    /** The doses and check-ins whose time is in (from, to]: each once, then the mark moves to {@code to}. */
    private void sendEvents(CarePlan plan, long from, long to) {
        if (to <= from) return;
        List<Medicine> meds = plan.prescription.medicines;
        List<String> names = new ArrayList<>();
        for (Medicine m : meds) names.add(m.name);
        for (ReplayFormat.Due<ReplayFormat.ReplayDose> due : ReplayFormat.dosesDue(clock, patient.doses, from, to)) {
            ReplayFormat.ReplayDose d = due.item;
            int k = ReplayFormat.matchMedicine(d.drug, names);
            long at = due.atMs;
            String what = d.drug + (d.mg > 0 ? " " + DemoReplay.trim(d.mg) + " mg" : "");
            if (k < 0) {
                Log.w(TAG, "replayed dose skipped: no medicine of the prescription matches it");
                DemoReplay.doseSent(this, false);
                Feed.add(this, DemoReplay.shifted(FeedLog.dose(at, null, what + ": no medicine of the prescription matches"), clock));
                continue;
            }
            String id = Medicines.logExtra(this, meds.get(k).medicineId, Instant.ofEpochMilli(at));
            DemoReplay.doseSent(this, id != null);
            Feed.add(this, DemoReplay.shifted(FeedLog.dose(at, id, what + ", logged as " + meds.get(k).name), clock));
        }
        QuickCheckIn quick = QuickCheckIns.of(plan);
        List<ReplayFormat.Due<ReplayFormat.CheckIn>> due = ReplayFormat.checkInsDue(clock, patient.checkIns, from, to);
        if (quick == null && !due.isEmpty()) Log.w(TAG, "replayed check-ins skipped: the plan has no movement check-in");
        for (ReplayFormat.Due<ReplayFormat.CheckIn> dc : due) {
            if (quick == null) continue;
            Answers a = quick.answers(ReplayFormat.reply(dc.item));
            if (a.asMap().isEmpty()) continue;
            // The diary's hour on the phone's clock: a whole hour already (rounded only in a zone of half hours)
            long hour = Math.min(ReplayFormat.nearestHour(dc.hourMs), dc.atMs);
            String id = QuickCheckIns.submitReplayed(this, quick, a, Instant.ofEpochMilli(hour),
                    Instant.ofEpochMilli(dc.atMs), CheckInResponse.TRIGGER_PROMPT);
            if (id != null) DemoReplay.checkInSent(this);
            Feed.add(this, DemoReplay.shifted(FeedLog.checkIn(dc.atMs, dc.hourMs, id, label(a)), clock));
        }
        DemoReplay.setEventsTo(this, to);
    }

    /** "kinesia: Discomforting akinesia · tremor: Slight", the pack's words without their notes in brackets. */
    static String label(Answers a) {
        StringBuilder sb = new StringBuilder();
        for (java.util.Map.Entry<String, Object> e : a.asMap().entrySet()) {
            String v = String.valueOf(e.getValue());
            int cut = v.indexOf(" (");
            if (sb.length() > 0) sb.append(" · ");
            sb.append(e.getKey()).append(": ").append(cut > 0 ? v.substring(0, cut) : v);
        }
        return sb.toString();
    }

    /** A day's segments; only one day is held at a time. */
    private List<ReplayFormat.Segment> day(int day) throws IOException {
        if (day == loadedDay) return loaded;
        loaded = null;   // let the previous day go first
        loadedDay = Integer.MIN_VALUE;
        ReplayFormat.DayFile f = patient.day(day);
        if (f != null) {
            File local = ReplayDownloader.localFile(DemoReplay.dir(this), f);
            try (InputStream in = new FileInputStream(local)) {
                loaded = ReplayFormat.readDay(in);
            }
        }
        loadedDay = day;
        return loaded;
    }

    private void sample(double tMs, short x, short y, short z, int countsPerG) {
        double g = ChunkBuilder.STANDARD_GRAVITY / countsPerG;
        builder.add(tMs, x * g, y * g, z * g);
        lastSampleMs = tMs;
    }

    /** From the builder, on the replay thread: saved as a watch chunk, then a sync is asked for. */
    private void chunk(AccelChunk c) {
        long now = System.currentTimeMillis();
        try {
            byte[] encoded = c.encode();
            String id = WatchChunks.save(this, encoded, true);
            DemoReplay.chunkSaved(this, c.endMs());
            FeedLog.Event ev = FeedLog.chunk(now, id, c.startMs, c.endMs(), c.samples(), encoded.length, c.rateHz);
            ev.shiftMs = clock.recAt(c.startMs) - c.startMs;
            Feed.add(this, ev);
            WorkScheduler.syncNow(this, WorkScheduler.REASON_ACTION, false, false);
        } catch (IOException e) {
            Log.w(TAG, "replayed chunk not saved: " + e.getClass().getSimpleName());
            FeedLog.Event ev = FeedLog.chunk(now, null, c.startMs, c.endMs(), c.samples(), 0, c.rateHz);
            ev.label = "not saved on the phone";
            ev.shiftMs = clock.recAt(c.startMs) - c.startMs;
            Feed.add(this, ev);
        }
    }

    /** Off, with why; when it finished, the notification stays to say so. */
    private void finish(String why, boolean done) {
        Log.i(TAG, done ? "replay finished" : "replay stopped");
        DemoReplay.off(this, why);
        if (builder != null) builder.flush();
        builder = null;
        Feed.add(this, FeedLog.info(System.currentTimeMillis(), why));
        if (done) {
            stopForeground(STOP_FOREGROUND_DETACH);
            Notification n = new Notification.Builder(this, CHANNEL)
                    .setSmallIcon(R.drawable.ic_stat_careloop)
                    .setContentTitle("Demo patient replay finished")
                    .setContentText(why)
                    .setContentIntent(open())
                    .setAutoCancel(true)
                    .build();
            getSystemService(NotificationManager.class).notify(NOTE_ID, n);
        }
        stopSelf();
    }

    private Notification note(String title, String text) {
        return new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_careloop)
                .setContentTitle(title)
                .setContentText(text)
                .setContentIntent(open())
                .setOngoing(true)
                .build();
    }

    private PendingIntent open() {
        return PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }
}
