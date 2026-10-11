package com.careloop.patient;

import android.content.Intent;

import androidx.navigation.NavController;

import com.careloop.patient.ui.help.HelpFragment;

/** Opens the screen named by an "open" value (from a notification or a message's action). Unknown values open Today. */
public final class OpenTargets {
    private OpenTargets() {}

    public static void open(NavController nav, String open, Intent intent) {
        switch (open) {
            case Config.OPEN_MEDICINES: nav.navigate(R.id.medicinesFragment); break;
            case Config.OPEN_MEDICINES_CHANGED: nav.navigate(R.id.medicinesChangedFragment); break;
            case Config.OPEN_CHECKIN: nav.navigate(R.id.checkInFragment); break;
            case Config.OPEN_CARE:
            case Config.OPEN_REQUESTS: nav.navigate(R.id.careFragment); break;
            case Config.OPEN_LABS: nav.navigate(R.id.labsFragment); break;
            case Config.OPEN_MESSAGES: nav.navigate(R.id.messagesFragment); break;
            case Config.OPEN_HELP:
                nav.navigate(R.id.helpFragment, HelpFragment.args(intent.getStringExtra(Config.EXTRA_RULE_ID)));
                break;
            default: nav.navigate(R.id.todayFragment); break;
        }
    }
}
