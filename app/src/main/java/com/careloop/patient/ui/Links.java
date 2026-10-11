package com.careloop.patient.ui;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.health.connect.HealthConnectManager;
import android.net.Uri;
import android.provider.Settings;

import androidx.fragment.app.Fragment;

/** Intents to other apps. The app needs no phone or calendar permission: it hands off to the dialer and calendar. */
public final class Links {
    private Links() {}

    /** Not public in the API 36 stub (see API_NOTES.md item 5), so the action string is used directly. */
    private static final String ACTION_HEALTH_HOME_SETTINGS = "android.health.connect.action.HEALTH_HOME_SETTINGS";
    /** Jetpack's settings action; the platform Health Connect app also handles it. */
    private static final String ACTION_HEALTH_CONNECT_SETTINGS = "androidx.health.ACTION_HEALTH_CONNECT_SETTINGS";

    /**
     * Opens this app's page in Health Connect. Some Android versions refuse that screen to ordinary apps
     * (SecurityException on Android 17), so fall back to Health Connect's own settings, then to this app's
     * system settings page.
     */
    public static void openHealthConnect(Fragment f) {
        Context ctx = f.requireContext();
        if (tryStart(f, new Intent(HealthConnectManager.ACTION_MANAGE_HEALTH_PERMISSIONS)
                .putExtra(Intent.EXTRA_PACKAGE_NAME, ctx.getPackageName()))) return;
        if (tryStart(f, new Intent(ACTION_HEALTH_HOME_SETTINGS))) return;
        if (tryStart(f, new Intent(ACTION_HEALTH_CONNECT_SETTINGS))) return;
        appSettings(f);
    }

    public static void notificationSettings(Fragment f) {
        if (tryStart(f, new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, f.requireContext().getPackageName()))) return;
        appSettings(f);
    }

    /** Opens the dialer with the number filled in. The patient presses call. */
    public static boolean dial(Fragment f, String number) {
        if (number == null || number.isEmpty()) return false;
        return tryStart(f, new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(number))));
    }

    public static boolean open(Fragment f, Uri uri) {
        return tryStart(f, new Intent(Intent.ACTION_VIEW, uri));
    }

    private static void appSettings(Fragment f) {
        tryStart(f, new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:" + f.requireContext().getPackageName())));
    }

    public static boolean tryStart(Fragment f, Intent i) {
        try {
            f.startActivity(i);
            return true;
        } catch (ActivityNotFoundException | SecurityException e) {
            return false;
        }
    }
}
