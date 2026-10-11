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
import androidx.navigation.NavGraph;
import androidx.navigation.fragment.NavHostFragment;
import androidx.navigation.ui.NavigationUI;

import com.careloop.patient.databinding.ActivityMainBinding;
import com.careloop.patient.privacy.VaultShredder;
import com.careloop.patient.privacy.WindowGuard;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

public class MainActivity extends AppCompatActivity {

    private static final Set<Integer> TABS = new HashSet<>(Arrays.asList(
            R.id.todayFragment, R.id.trendsFragment, R.id.careFragment, R.id.privacyFragment));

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
            binding.bottomNav.setVisibility(TABS.contains(dest.getId()) ? View.VISIBLE : View.GONE);
            ViewCompat.requestApplyInsets(binding.getRoot());
        });

        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            boolean navVisible = binding.bottomNav.getVisibility() == View.VISIBLE;
            int bottom = navVisible ? 0 : Math.max(bars.bottom, ime.bottom);
            binding.navHost.setPadding(bars.left, bars.top, bars.right, bottom);
            return insets;   // BottomNavigationView pads itself for the nav bar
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
        if (p.isShredDone()) {
            goEnded();
        } else if (p.hasEnrollment() && WindowGuard.isExpired(this, LocalDate.now())) {
            CareLoopApp.io(() -> {
                VaultShredder.shred(this, Config.REASON_WINDOW_ENDED);
                CareLoopApp.main(this::goEnded);
            });
        }
    }

    private void goEnded() {
        if (nav.getCurrentDestination() != null
                && nav.getCurrentDestination().getId() != R.id.windowEndedFragment) {
            nav.navigate(R.id.action_global_window_ended);
        }
    }

    private void handleOpen(Intent intent) {
        if (intent == null) return;
        String open = intent.getStringExtra(Config.EXTRA_OPEN);
        Prefs p = Prefs.get(this);
        if (Config.OPEN_CHECKIN.equals(open) && p.isOnboardingDone() && !p.isShredDone()) {
            nav.navigate(R.id.action_global_check_in);
        } else if (Config.OPEN_CARE.equals(open) && p.isOnboardingDone() && !p.isShredDone()) {
            nav.navigate(R.id.careFragment);
        }
    }

    private int resolveStart() {
        Prefs p = Prefs.get(this);
        if (p.isShredDone()) return R.id.windowEndedFragment;
        if (!p.hasEnrollment()) return R.id.welcomeFragment;
        if (!p.isOnboardingDone()) return R.id.healthAccessFragment;
        return R.id.todayFragment;
    }
}
