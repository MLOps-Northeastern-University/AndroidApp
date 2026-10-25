package com.careloop.patient.debugtools;

import android.content.Context;

public final class SyntheticWatch {
    private SyntheticWatch() {}
    public static boolean isAvailable() { return false; }
    public static String run(Context ctx) { return "Not available in release builds"; }
}
