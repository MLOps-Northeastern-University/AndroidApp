package com.careloop.patient.debugtools;

import android.content.Context;

import java.util.function.Consumer;

/** Release builds: no COPS replay (see the debug CopsStream). */
public final class CopsStream {
    private CopsStream() {}
    public static String run(Context ctx, Consumer<String> progress) { return "Not available in release builds"; }
}
