package com.careloop.patient.wear;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

/** The watch's two notifications: the recorder's own, and a prompt to start it. Neither shows health data. */
final class Notes {
    static final int ID_RECORDING = 1;
    static final int ID_ASK = 2;
    private static final String CH_RECORDING = "recording";
    private static final String CH_SETUP = "setup";

    private Notes() {}

    static Notification recording(Context ctx, boolean listening) {
        channels(ctx);
        return builder(ctx, CH_RECORDING)
                .setContentTitle(ctx.getString(listening ? R.string.note_recording : R.string.note_waiting))
                .setOngoing(true)
                .build();
    }

    /** When the phone turned recording on but the watch could not start it from the background. */
    static void askToStart(Context ctx) {
        channels(ctx);
        Notification n = builder(ctx, CH_SETUP)
                .setContentTitle(ctx.getString(R.string.note_ask_title))
                .setContentText(ctx.getString(R.string.note_ask_body))
                .setAutoCancel(true)
                .build();
        manager(ctx).notify(ID_ASK, n);
    }

    static void update(Context ctx, boolean listening) {
        manager(ctx).notify(ID_RECORDING, recording(ctx, listening));
    }

    static void cancelAsk(Context ctx) { manager(ctx).cancel(ID_ASK); }

    static void cancelAll(Context ctx) { manager(ctx).cancelAll(); }

    private static Notification.Builder builder(Context ctx, String channel) {
        PendingIntent open = PendingIntent.getActivity(ctx, 0, new Intent(ctx, MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification publicVersion = new Notification.Builder(ctx, channel)
                .setSmallIcon(R.drawable.ic_stat_careloop)
                .setContentTitle(ctx.getString(R.string.note_public))
                .build();
        return new Notification.Builder(ctx, channel)
                .setSmallIcon(R.drawable.ic_stat_careloop)
                .setContentIntent(open)
                .setVisibility(Notification.VISIBILITY_PRIVATE)
                .setPublicVersion(publicVersion)
                .setCategory(Notification.CATEGORY_SERVICE);
    }

    private static void channels(Context ctx) {
        NotificationManager nm = manager(ctx);
        nm.createNotificationChannel(new NotificationChannel(CH_RECORDING, ctx.getString(R.string.channel_recording),
                NotificationManager.IMPORTANCE_LOW));
        nm.createNotificationChannel(new NotificationChannel(CH_SETUP, ctx.getString(R.string.channel_setup),
                NotificationManager.IMPORTANCE_DEFAULT));
    }

    private static NotificationManager manager(Context ctx) {
        return ctx.getSystemService(NotificationManager.class);
    }
}
