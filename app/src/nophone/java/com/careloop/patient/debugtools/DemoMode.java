package com.careloop.patient.debugtools;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

import androidx.fragment.app.Fragment;

/** Release builds: no demo mode and no demo patient replay (see the debug DemoMode). */
public final class DemoMode {
    private DemoMode() {}
    public static boolean isAvailable() { return false; }
    public static void init(Context ctx) {}
    public static String watchLine(Context ctx) { return null; }
    public static boolean isReplaying(Context ctx) { return false; }
    public static void today(Fragment f, ViewGroup slot) { slot.setVisibility(View.GONE); }
    public static void presets(Fragment f, ViewGroup slot) {}
}
