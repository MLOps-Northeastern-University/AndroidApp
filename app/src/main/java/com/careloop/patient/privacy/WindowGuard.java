package com.careloop.patient.privacy;

import android.content.Context;

import com.careloop.patient.Prefs;

import java.time.LocalDate;

/** The monitoring window, from plain prefs so it can be checked even when the vault cannot be read. */
public final class WindowGuard {
    private WindowGuard() {}

    /** True once the last day of the window has passed. */
    public static boolean isOver(Context ctx, LocalDate today) {
        Prefs p = Prefs.get(ctx);
        LocalDate end = p.monitoringEnd();
        return p.isEnrolled() && end != null && today.isAfter(end);
    }
}
