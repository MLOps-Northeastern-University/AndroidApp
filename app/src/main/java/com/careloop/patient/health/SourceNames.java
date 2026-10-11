package com.careloop.patient.health;

import android.content.Context;

import com.careloop.patient.Config;
import com.careloop.patient.R;

/** Friendly names for Health Connect data origins. Unknown packages are shown as-is. */
public final class SourceNames {
    private SourceNames() {}

    public static String friendly(Context ctx, String pkg) {
        if (pkg == null) return null;
        if ("com.google.android.apps.fitness".equals(pkg)) return "Fit";
        if ("com.fitbit.FitbitMobile".equals(pkg)) return "Fitbit";
        if ("com.google.android.apps.healthdata".equals(pkg)) return "Health Connect";
        if (pkg.startsWith("com.android.healthconnect.phone")) return "This phone";
        if (Config.MANUAL_SOURCE.equals(pkg)) return ctx.getString(R.string.source_manual);
        if (ctx.getPackageName().equals(pkg)) return "Demo data";
        return pkg;
    }
}
