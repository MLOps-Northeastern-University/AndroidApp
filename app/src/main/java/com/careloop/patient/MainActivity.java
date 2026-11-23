package com.careloop.patient;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.navigation.NavController;
import androidx.navigation.NavDestination;
import androidx.navigation.NavGraph;
import androidx.navigation.fragment.NavHostFragment;
import androidx.navigation.ui.NavigationUI;

import com.careloop.patient.data.LocalStore;
import com.careloop.patient.databinding.ActivityMainBinding;
import com.careloop.patient.privacy.Cleanup;
import com.careloop.patient.privacy.WindowGuard;
import com.careloop.patient.sync.WorkScheduler;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

public class MainActivity extends AppCompatActivity {
    private boolean onTab;           // the screen is one of the tabs, so the bottom bar shows
    private boolean keyboardOpen;    // except while the keyboard is up

    private static final Set<Integer> TABS = new HashSet<>(Arrays.asList(R.id.todayFragment, R.id.medicinesFragment,
            R.id.careFragment, R.id.messagesFragment, R.id.youFragment));
    private static final Set<Integer> ONBOARDING = new HashSet<>(Arrays.asList(R.id.welcomeFragment,
            R.id.consentFragment, R.id.enrollFragment, R.id.confirmTeamFragment, R.id.healthAccessFragment,
            R.id.notificationsFragment));

    private ActivityMainBinding binding;
    private NavController nav;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        EdgeToEdge.enable(this);
        super.onCreate(savedInstanceState);
        binding = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        NavHostFragment host = (NavHostFragment) getSupportFragmentManager().findFragmentById(R.id.nav_host);
        nav = host.getNavController();
        NavGraph graph = nav.getNavInflater().inflate(R.navigation.nav_graph);
        graph.setStartDestination(resolveStart());
        nav.setGraph(graph, null);   // restores the back stack after process death

        NavigationUI.setupWithNavController(binding.bottomNav, nav);
        nav.addOnDestinationChangedListener((c, dest, args) -> {
            onTab = TABS.contains(dest.getId());
            binding.bottomNav.setVisibility(onTab && !keyboardOpen ? View.VISIBLE : View.GONE);
            ViewCompat.requestApplyInsets(binding.getRoot());
        });

        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            // While typing (a reply in Messages), the tabs step aside so the text box sits on the keyboard.
            keyboardOpen = insets.isVisible(WindowInsetsCompat.Type.ime());
            boolean navVisible = onTab && !keyboardOpen;
            if ((binding.bottomNav.getVisibility() == View.VISIBLE) != navVisible) {
                binding.bottomNav.setVisibility(navVisible ? View.VISIBLE : View.GONE);
            }
            int bottom = navVisible ? 0 : Math.max(bars.bottom, ime.bottom);
            binding.navHost.setPadding(bars.left, bars.top, bars.right, bottom);
            return insets;   // BottomNavigationView pads itself for the nav bar
        });

        CareLoopApp.UNREAD.observe(this, n -> {
            if (n != null && n > 0) binding.bottomNav.getOrCreateBadge(R.id.messagesFragment).setNumber(n);
            else binding.bottomNav.removeBadge(R.id.messagesFragment);
        });
        CareLoopApp.ENDED.observe(this, ended -> {
            if (ended != null && ended) {
                CareLoopApp.ENDED.setValue(false);
                reroute();
            }
        });

        if (savedInstanceState == null) handleOpen(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleOpen(intent);
    }

    @Override
    protected void onResume() {
        super.onResume();
        Prefs p = Prefs.get(this);
        if (p.isEnded() || !p.isEnrolled()) {
            reroute();
        } else if (WindowGuard.isOver(this, LocalDate.now())) {
            CareLoopApp.net(() -> {
                Cleanup.run(this, Prefs.ENDED_BY_CARE_TEAM);
                CareLoopApp.main(this::reroute);
            });
        } else if (p.isOnboardingDone()) {
            if (System.currentTimeMillis() - p.lastSyncMs() > Config.OPEN_SYNC_MIN_INTERVAL_MS) {
                WorkScheduler.syncNow(this, WorkScheduler.REASON_OPEN, false, false);
            }
            android.content.Context app = getApplicationContext();
            CareLoopApp.db(() -> CareLoopApp.UNREAD.postValue(LocalStore.get(app).unreadCount()));
        }
    }

    /** After the app's state changed underneath the screen: ended, signed out, or forgotten. */
    private void reroute() {
        Prefs p = Prefs.get(this);
        NavDestination cur = nav.getCurrentDestination();
        int here = cur == null ? 0 : cur.getId();
        if (p.isEnded()) {
            if (here != R.id.endedFragment) nav.navigate(R.id.action_global_ended);
        } else if (!p.isEnrolled() && !ONBOARDING.contains(here)) {
            // Signed out in the background: leave any screen of the old enrollment, not only the tabs, so
            // nothing there can try to save into the deleted data.
            nav.navigate(R.id.action_global_welcome);
        }
    }

    private void handleOpen(Intent intent) {
        if (intent == null) return;
        String open = intent.getStringExtra(Config.EXTRA_OPEN);
        Prefs p = Prefs.get(this);
        if (open == null || !p.isOnboardingDone() || p.isEnded()) return;
        if (Config.OPEN_QUICK.equals(open)) {
            // Over whatever is open: the patient tapped an answer, and the next question comes straight up.
            long hour = intent.getLongExtra(Config.EXTRA_QUICK_HOUR, 0L);
            Integer move = intent.hasExtra(Config.EXTRA_QUICK_MOVE) ? intent.getIntExtra(Config.EXTRA_QUICK_MOVE, 0) : null;
            com.careloop.patient.notify.Notifications.cancel(this, Config.NOTIF_QUICK);
            if (hour != 0L) {
                com.careloop.patient.ui.checkin.QuickCheckInSheet.offer(this, java.time.Instant.ofEpochMilli(hour),
                        intent.getStringExtra(Config.EXTRA_QUICK_TRIGGER), move);
            }
            intent.removeExtra(Config.EXTRA_OPEN);   // a rotation must not ask again
            return;
        }
        OpenTargets.open(nav, open, intent);
    }

    private int resolveStart() {
        Prefs p = Prefs.get(this);
        if (p.isEnded()) return R.id.endedFragment;
        if (!p.isEnrolled()) return R.id.welcomeFragment;
        if (!p.isOnboardingDone()) return R.id.confirmTeamFragment;
        return R.id.todayFragment;
    }
}
