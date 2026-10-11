package com.careloop.patient.ui;

import android.os.Bundle;

import androidx.annotation.IdRes;
import androidx.fragment.app.Fragment;
import androidx.navigation.NavController;
import androidx.navigation.NavDestination;
import androidx.navigation.fragment.NavHostFragment;

/**
 * Navigation by action that ignores a second tap. On a slow phone two taps can both run before the screen
 * changes; the second then starts from the new screen, which has no such action, and navigate() would throw.
 */
public final class Nav {
    private Nav() {}

    public static void go(Fragment f, @IdRes int action) { go(f, action, null); }

    public static void go(Fragment f, @IdRes int action, Bundle args) {
        if (!f.isAdded()) return;
        NavController nav = NavHostFragment.findNavController(f);
        NavDestination here = nav.getCurrentDestination();
        if (here == null || here.getAction(action) == null) return;   // the first tap already left
        nav.navigate(action, args);
    }
}
