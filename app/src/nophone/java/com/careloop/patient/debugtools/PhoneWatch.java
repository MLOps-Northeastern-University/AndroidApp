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
}
