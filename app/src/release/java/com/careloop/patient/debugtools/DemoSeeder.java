package com.careloop.patient.debugtools;

import android.content.Context;

public final class DemoSeeder {
    private DemoSeeder() {}
    public static boolean isAvailable() { return false; }
    public static String[] writePermissions() { return new String[0]; }
    public static String seed(Context ctx) { return "Not available in release builds"; }
    public static String remove(Context ctx) { return "Not available in release builds"; }
}
