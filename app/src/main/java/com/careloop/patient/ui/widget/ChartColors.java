package com.careloop.patient.ui.widget;

import android.view.View;

import com.google.android.material.color.MaterialColors;

/** Resolves theme color attributes at draw time, so charts follow light and dark mode. */
public final class ChartColors {
    private ChartColors() {}

    public static int resolve(View v, int attr) {
        return MaterialColors.getColor(v, attr);
    }
}
