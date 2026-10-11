package com.careloop.patient.debugtools;

import android.content.Context;

public final class Replay {
    private Replay() {}
    public static boolean isAvailable() { return false; }
    public static String run(Context ctx, boolean toHealthConnect) { return "Not available in release builds"; }
}
