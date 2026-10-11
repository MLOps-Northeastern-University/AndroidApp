package com.careloop.patient.privacy;

import android.content.Context;

import com.careloop.patient.Prefs;
import com.careloop.patient.core.RecoveryWindow;

import java.time.LocalDate;

public final class WindowGuard {
    private WindowGuard() {}
    public static RecoveryWindow window(Context ctx) {
        Prefs p = Prefs.get(ctx);
        if (!p.hasEnrollment()) return null;
        return new RecoveryWindow(p.getDischargeDate(), p.getWindowDays());
    }
    public static boolean isExpired(Context ctx, LocalDate today) {
        RecoveryWindow w = window(ctx);
        return w != null && w.state(today) == RecoveryWindow.STATE_EXPIRED;
    }
    public static boolean isActive(Context ctx, LocalDate today) {
        RecoveryWindow w = window(ctx);
        return w != null && w.state(today) == RecoveryWindow.STATE_ACTIVE;
    }
}
