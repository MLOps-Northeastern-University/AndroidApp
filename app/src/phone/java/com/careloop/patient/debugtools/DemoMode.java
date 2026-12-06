package com.careloop.patient.debugtools;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.fragment.app.Fragment;

import com.careloop.patient.CareLoopApp;
import com.careloop.patient.core.sync.Outbox;
import com.careloop.patient.data.LocalStore;
import com.careloop.patient.databinding.DemoTodayCardBinding;
import com.careloop.patient.ui.Format;

import java.time.Instant;
import java.time.ZoneId;
import java.util.Locale;

/**
 * Debug and staging builds only: demo mode, while a demo patient is replayed live as the watch (DemoReplay). Today
 * shows a card for it at the top, the watch card treats the replay as the watch, and Demo tools offers the demo
 * patients as presets (DemoPresets). The live feed (LiveFeedActivity) shows what is sent and what the server said.
 * Release builds get a stub that shows nothing.
 */
public final class DemoMode {
    private DemoMode() {}

    public static boolean isAvailable() { return true; }

    /** At the app's start: the feed hears the sync, and a replay that was on goes on. */
    public static void init(Context ctx) {
        Context app = ctx.getApplicationContext();
        Feed.listen(app);
        CareLoopApp.io(() -> DemoReplay.poke(app));
    }

    /**
     * A demo patient's replay is on: it sends the diary's doses and check-ins itself, so the app must not ask the
     * person holding the phone (no check-in card, check-in or dose notifications), or their taps mix into its data.
     */
    public static boolean isReplaying(Context ctx) { return DemoReplay.isOn(ctx); }

    /** The watch card's line in demo mode ("Demo watch: COPS-41, recording"), or null when no replay runs. */
    public static String watchLine(Context ctx) {
        String id = DemoReplay.replayingId(ctx);
        if (id == null) return null;
        return "Demo watch: " + id + " replayed live, " + watchState(ctx);
    }

    /** "connected, recording", "connected, off the wrist", or "not connected". */
    static String watchState(Context ctx) {
        if (!DemoReplay.isConnected(ctx)) return "not connected (open CareLoop)";
        if (DemoReplay.isWorn(ctx)) return "connected, recording";
        String next = DemoReplay.nextData(ctx);   // off the main thread, as every caller is
        return "connected, off the wrist" + (next == null ? "" : ", " + next);
    }

    /** Today's demo card: shown while a replay runs, hidden otherwise. On the main thread. */
    public static void today(Fragment f, ViewGroup slot) {
        Context app = f.requireContext().getApplicationContext();
        DemoTodayCardBinding b = (DemoTodayCardBinding) slot.getTag();
        if (b == null) {
            b = DemoTodayCardBinding.inflate(LayoutInflater.from(f.requireContext()), slot, true);
            slot.setTag(b);
            b.demoTodayFeed.setOnClickListener(v -> LiveFeedActivity.open(v.getContext()));
            b.demoTodayStop.setOnClickListener(v -> CareLoopApp.io(() -> DemoReplay.stop(app)));
        }
        DemoTodayCardBinding card = b;
        CareLoopApp.io(() -> {
            String id = DemoReplay.replayingId(app);
            if (id == null) {
                CareLoopApp.main(() -> slot.setVisibility(View.GONE));
                return;
            }
            String title = "Demo patient " + id + " · live";
            String rec = DemoReplay.recordingNow(app);
            String day = rec == null ? "" : rec;
            StringBuilder watch = new StringBuilder("Watch ").append(watchState(app));
            long last = Feed.counters(app).lastSentMs;
            if (last > 0) watch.append(" · last upload ").append(time(last));
            int waiting = LocalStore.get(app).outboxCounts(java.util.Collections.singletonList(Outbox.WATCH)).get(Outbox.WATCH);
            if (waiting > 0) watch.append(" · ").append(waiting).append(waiting == 1 ? " chunk waiting" : " chunks waiting");
            String watchLine = watch.toString();
            CareLoopApp.main(() -> {
                if (!f.isAdded() || f.getView() == null) return;
                slot.setVisibility(View.VISIBLE);
                card.demoTodayTitle.setText(title);
                card.demoTodayDay.setText(day);
                card.demoTodayWatch.setText(watchLine);
                card.demoTodayDot.setAlpha(DemoReplay.isConnected(app) ? 1f : 0.3f);
            });
        });
    }

    /** Demo tools' presets card. On the main thread. */
    public static void presets(Fragment f, ViewGroup slot) {
        new DemoPresets(f, slot).start();
    }

    static String time(long epochMs) {
        return Format.time(Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()).toLocalTime());
    }
}
