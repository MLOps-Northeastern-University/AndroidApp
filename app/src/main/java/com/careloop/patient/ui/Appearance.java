package com.careloop.patient.ui;

import androidx.appcompat.app.AppCompatDelegate;

import com.careloop.patient.Prefs;

/** Light or dark: the phone's setting by default, or the patient's choice on You (Prefs.theme). */
public final class Appearance {
    private Appearance() {}

    public static void apply(String theme) {
        int mode = Prefs.THEME_LIGHT.equals(theme) ? AppCompatDelegate.MODE_NIGHT_NO
                : Prefs.THEME_DARK.equals(theme) ? AppCompatDelegate.MODE_NIGHT_YES
                : AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM;
        // Redraws open screens only when the mode actually changes.
        if (AppCompatDelegate.getDefaultNightMode() != mode) AppCompatDelegate.setDefaultNightMode(mode);
    }
}
