package com.careloop.patient.debugtools;

import android.content.Context;

public final class PhoneAccel {
    private PhoneAccel() {}
    public static boolean isAvailable(Context ctx) { return false; }
    public static String run(Context ctx) { return "Not available in release builds"; }
}
