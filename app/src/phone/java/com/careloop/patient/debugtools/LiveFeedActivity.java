package com.careloop.patient.debugtools;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;

import androidx.appcompat.app.AppCompatActivity;

import com.careloop.patient.CareLoopApp;
import com.careloop.patient.core.sync.Outbox;
import com.careloop.patient.data.LocalStore;
import com.careloop.patient.databinding.ActivityLiveFeedBinding;
import com.careloop.patient.databinding.DemoFeedRowBinding;
import com.careloop.patient.sync.WorkScheduler;
import com.careloop.patient.ui.Format;
import com.google.android.material.color.MaterialColors;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Debug and staging builds only: demo mode's live feed. The latest events of the replay (each chunk, dose and
 * check-in) with what the server answered, as the sync reported it; today's counts; when an upload last went through;
 * and what still waits in the outbox. It reads again every few seconds while it shows.
 */
public final class LiveFeedActivity extends AppCompatActivity {
    private static final long REFRESH_MS = 3_000;
    private static final int SHOWN = 100;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable refresh = this::refresh;
    private ActivityLiveFeedBinding b;
    private String shownKey;   // what the list shows, so it is drawn again only when something changed

    public static void open(Context ctx) {
        ctx.startActivity(new Intent(ctx, LiveFeedActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        b = ActivityLiveFeedBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        Ui.fitSystemBars(b.getRoot());
        Context app = getApplicationContext();
        b.feedSync.setOnClickListener(v -> WorkScheduler.syncNow(app, WorkScheduler.REASON_MANUAL, false, false));
        b.feedStop.setOnClickListener(v -> CareLoopApp.io(() -> {
            DemoReplay.stop(app);
            main.post(this::refresh);
        }));
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    @Override
    protected void onPause() {
        main.removeCallbacks(refresh);
        super.onPause();
    }

    private void refresh() {
        main.removeCallbacks(refresh);
        Context app = getApplicationContext();
        CareLoopApp.io(() -> {
            List<FeedLog.Event> events = Feed.events(app);
            FeedLog.Counters c = Feed.counters(app);
            LocalStore store = LocalStore.get(app);
            Map<String, Integer> counts = store.outboxCounts(Outbox.SEND_ORDER);
            Set<String> queued = new HashSet<>();
            for (String t : new String[]{Outbox.WATCH, Outbox.DOSE, Outbox.RESPONSE}) queued.addAll(store.dao().outboxIds(t));
            String id = DemoReplay.replayingId(app);
            String rec = DemoReplay.recordingNow(app);
            String sub = id == null ? "No replay running" : "Demo patient " + id + " · live · "
                    + (rec == null ? "" : DemoPresets.lower(rec) + " · ") + "watch " + DemoMode.watchState(app);
            boolean live = id != null && DemoReplay.isConnected(app);
            main.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                render(events, c, counts, queued, sub, live, id != null);
            });
        });
        main.postDelayed(refresh, REFRESH_MS);
    }

    private void render(List<FeedLog.Event> events, FeedLog.Counters c, Map<String, Integer> counts, Set<String> queued,
                        String sub, boolean live, boolean on) {
        b.feedSub.setText(sub);
        b.feedDot.setAlpha(live ? 1f : 0.3f);
        b.feedStop.setEnabled(on);
        b.feedChunks.setText(c.chunks == c.chunksSent ? String.format(Locale.US, "%d", c.chunks)
                : String.format(Locale.US, "%d (%d sent)", c.chunks, c.chunksSent));
        b.feedMinutes.setText(String.format(Locale.US, "%.0f", c.minutesSent));
        b.feedDoses.setText(String.format(Locale.US, "%d", c.doses));
        b.feedCheckins.setText(String.format(Locale.US, "%d", c.checkIns));
        b.feedUpload.setText(c.lastSentMs == 0 ? "No upload accepted yet"
                : "Last upload accepted at " + clock(c.lastSentMs) + " (" + Format.ago(this, c.lastSentMs) + ")");
        b.feedOutbox.setText(FeedLog.outboxLine(counts));

        StringBuilder key = new StringBuilder();
        int n = Math.min(SHOWN, events.size());
        for (int i = 0; i < n; i++) {
            FeedLog.Event e = events.get(i);
            key.append(e.seq).append(e.state).append(e.tries).append(queued.contains(e.clientId)).append(';');
        }
        b.feedEmpty.setVisibility(events.isEmpty() ? View.VISIBLE : View.GONE);
        if (key.toString().equals(shownKey)) return;
        shownKey = key.toString();
        b.feedList.removeAllViews();
        LayoutInflater inflater = getLayoutInflater();
        for (int i = 0; i < n; i++) row(inflater, events.get(i), queued.contains(events.get(i).clientId));
    }

    private void row(LayoutInflater inflater, FeedLog.Event e, boolean inOutbox) {
        DemoFeedRowBinding r = DemoFeedRowBinding.inflate(inflater, b.feedList, true);
        r.rowTime.setText(when(e, e.atMs));
        String title, detail;
        switch (e.kind) {
            case FeedLog.CHUNK:
                title = "Wrist movement " + clockOf(e, e.startMs) + " to " + clockOf(e, e.endMs);
                detail = e.label.isEmpty()
                        ? String.format(Locale.US, "%,d samples · %s · %.1f min", e.samples, ReplayStorage.size(e.bytes), e.minutes)
                        : e.label;
                break;
            case FeedLog.DOSE:
                title = "Dose taken";
                detail = e.label;
                break;
            case FeedLog.CHECK_IN:
                title = "Check-in about " + Format.time(timeOf(e, e.startMs)) + " to " + Format.time(timeOf(e, e.endMs));
                detail = e.label;
                break;
            default:
                title = e.label;
                detail = "";
        }
        r.rowTitle.setText(title);
        r.rowDetail.setText(detail);
        r.rowDetail.setVisibility(detail.isEmpty() ? View.GONE : View.VISIBLE);
        r.rowState.setText(FeedLog.stateText(e, inOutbox));
        int attr;
        switch (FeedLog.tone(e, inOutbox)) {
            case FeedLog.TONE_GOOD: attr = androidx.appcompat.R.attr.colorPrimary; break;
            case FeedLog.TONE_WARN: attr = com.google.android.material.R.attr.colorTertiary; break;
            case FeedLog.TONE_BAD: attr = androidx.appcompat.R.attr.colorError; break;
            default: attr = com.google.android.material.R.attr.colorOnSurfaceVariant;
        }
        r.rowState.setTextColor(MaterialColors.getColor(r.rowState, attr));
    }

    /** The time in the recording's clock when the event has one ("Day 1 16:42:10"), else the phone's. */
    private static String when(FeedLog.Event e, long ms) {
        if (e.shiftMs == FeedLog.NO_SHIFT) return clock(ms);
        long rec = ms + e.shiftMs;
        return "Day " + (Math.floorDiv(rec, ReplayFormat.Clock.DAY_MS) + 1) + "\n" + clockOf(e, ms);
    }

    private static String clockOf(FeedLog.Event e, long ms) {
        return timeOf(e, ms).format(DateTimeFormatter.ofLocalizedTime(FormatStyle.MEDIUM).withLocale(Locale.getDefault()));
    }

    private static java.time.LocalTime timeOf(FeedLog.Event e, long ms) {
        return e.shiftMs == FeedLog.NO_SHIFT ? local(ms) : ReplayFormat.recordingTime(ms + e.shiftMs);
    }

    private static java.time.LocalTime local(long ms) {
        return Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalTime();
    }

    private static String clock(long ms) {
        return local(ms).format(DateTimeFormatter.ofLocalizedTime(FormatStyle.MEDIUM).withLocale(Locale.getDefault()));
    }
}
