package com.careloop.patient.debugtools;

import android.content.Context;

/** Release builds: the phone never records its own motion as the watch (see the debug PhoneWatch). */
public final class PhoneWatch {
    private PhoneWatch() {}
    public static boolean isAvailable(Context ctx) { return false; }
    public static boolean isOn(Context ctx) { return false; }
    public static String set(Context ctx, boolean on) { return "Not available in release builds"; }
    public static String poke(Context ctx) { return null; }
    public static void open(Context ctx) {}
    public static boolean isRecordNow(Context ctx) { return false; }
    public static String setRecordNow(Context ctx, boolean on) { return null; }
    public static boolean isLive(Context ctx) { return false; }
    public static String setLive(Context ctx, boolean live) { return null; }
    public static String status(Context ctx) { return null; }
    public static String pausedReason(Context ctx) { return null; }
    public static boolean isBackgroundAllowed(Context ctx) { return false; }
    public static void askBackgroundAllowed(Context ctx) {}
}
