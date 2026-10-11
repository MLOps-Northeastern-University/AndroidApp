package com.careloop.patient.ui.onboarding;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.health.connect.HealthConnectManager;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;

import com.google.android.material.color.MaterialColors;
import com.careloop.patient.R;
import com.careloop.patient.databinding.FragmentHealthAccessBinding;
import com.careloop.patient.databinding.ItemAccessRowBinding;
import com.careloop.patient.health.HealthConnectGateway;
import com.careloop.patient.health.HealthPerms;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

public class HealthAccessFragment extends Fragment {

    /** Not public in the API 36 stub (see API_NOTES.md item 5), so the action string is used directly. */
    private static final String ACTION_HEALTH_HOME_SETTINGS = "android.health.connect.action.HEALTH_HOME_SETTINGS";

    /** One row on the access screen. A row is allowed only when every permission in it is granted. */
    public static final class AccessItem {
        public final int labelRes;
        public final String[] permissions;
        AccessItem(int labelRes, String... permissions) {
            this.labelRes = labelRes;
            this.permissions = permissions;
        }
        public boolean granted(Context ctx) {
            for (String p : permissions) {
                if (ctx.checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) return false;
            }
            return true;
        }
    }

    public static final List<AccessItem> ITEMS = Arrays.asList(
            new AccessItem(R.string.access_item_steps, HealthPerms.READ_STEPS, HealthPerms.READ_DISTANCE),
            new AccessItem(R.string.access_item_hr, HealthPerms.READ_HEART_RATE, HealthPerms.READ_RESTING_HEART_RATE),
            new AccessItem(R.string.access_item_spo2, HealthPerms.READ_OXYGEN_SATURATION),
            new AccessItem(R.string.access_item_rr, HealthPerms.READ_RESPIRATORY_RATE),
            new AccessItem(R.string.access_item_sleep, HealthPerms.READ_SLEEP),
            new AccessItem(R.string.access_item_vo2, HealthPerms.READ_VO2_MAX),
            new AccessItem(R.string.access_item_weight, HealthPerms.READ_WEIGHT),
            new AccessItem(R.string.access_item_bp, HealthPerms.READ_BLOOD_PRESSURE),
            new AccessItem(R.string.access_item_background, HealthPerms.READ_IN_BACKGROUND),
            new AccessItem(R.string.access_item_meds, HealthPerms.READ_MEDICAL_DATA_MEDICATIONS));

    /** Jetpack's settings action; the platform Health Connect app also handles it. */
    private static final String ACTION_HEALTH_CONNECT_SETTINGS = "androidx.health.ACTION_HEALTH_CONNECT_SETTINGS";

    /**
     * Opens this app's page in Health Connect. Some Android versions refuse that screen to ordinary apps
     * (SecurityException on Android 17), so fall back to Health Connect's own settings, then to this app's
     * system settings page.
     */
    public static void openHealthConnect(Fragment f) {
        Context ctx = f.requireContext();
        if (tryStart(f, new Intent(HealthConnectManager.ACTION_MANAGE_HEALTH_PERMISSIONS)
                .putExtra(Intent.EXTRA_PACKAGE_NAME, ctx.getPackageName()))) return;
        openHealthConnectHome(f);
    }

    /** Opens the Health Connect home screen (also used when there are no recent readings). */
    public static void openHealthConnectHome(Fragment f) {
        if (tryStart(f, new Intent(ACTION_HEALTH_HOME_SETTINGS))) return;
        if (tryStart(f, new Intent(ACTION_HEALTH_CONNECT_SETTINGS))) return;
        tryStart(f, new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:" + f.requireContext().getPackageName())));
    }

    private static boolean tryStart(Fragment f, Intent i) {
        try {
            f.startActivity(i);
            return true;
        } catch (ActivityNotFoundException | SecurityException e) {
            return false;
        }
    }

    private FragmentHealthAccessBinding binding;
    private ActivityResultLauncher<String[]> launcher;
    private final List<ItemAccessRowBinding> rows = new ArrayList<>();
    private int launches;

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null) launches = savedInstanceState.getInt("launches", 0);
        launcher = registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(),
                (Map<String, Boolean> result) -> refresh());
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt("launches", launches);
    }

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentHealthAccessBinding.inflate(inflater, container, false);
        rows.clear();
        for (AccessItem item : ITEMS) {
            ItemAccessRowBinding row = ItemAccessRowBinding.inflate(inflater, binding.accessList, true);
            row.accessRowName.setText(item.labelRes);
            rows.add(row);
        }
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        binding.accessAllow.setOnClickListener(v -> {
            launcher.launch(HealthPerms.requestArray());
            launches++;
        });
        binding.accessOpenHc.setOnClickListener(v -> openHealthConnect(this));
        binding.accessContinue.setOnClickListener(v ->
                NavHostFragment.findNavController(this).navigate(R.id.action_health_access_to_notifications));
    }

    @Override
    public void onResume() {
        super.onResume();
        refresh();
    }

    private void refresh() {
        if (!isAdded() || binding == null) return;
        Context ctx = requireContext();
        boolean available = new HealthConnectGateway(ctx).isAvailable();
        binding.accessBody.setText(available ? R.string.access_body : R.string.access_unavailable);
        binding.accessAllow.setEnabled(available);

        int allowedColor = MaterialColors.getColor(binding.getRoot(), com.google.android.material.R.attr.colorPrimary);
        int deniedColor = MaterialColors.getColor(binding.getRoot(), com.google.android.material.R.attr.colorOnSurfaceVariant);
        int allowed = 0;
        for (int i = 0; i < ITEMS.size(); i++) {
            boolean ok = ITEMS.get(i).granted(ctx);
            if (ok) allowed++;
            ItemAccessRowBinding row = rows.get(i);
            row.accessRowStatus.setText(ok ? R.string.access_allowed : R.string.access_not_allowed);
            row.accessRowStatus.setTextColor(ok ? allowedColor : deniedColor);
        }
        binding.accessCount.setText(getString(R.string.access_count, allowed, ITEMS.size()));

        boolean steps = ctx.checkSelfPermission(HealthPerms.READ_STEPS) == PackageManager.PERMISSION_GRANTED;
        binding.accessNeedSteps.setVisibility(steps ? View.GONE : View.VISIBLE);
        binding.accessContinue.setEnabled(steps);
        binding.accessOpenHc.setVisibility(!steps && launches >= 2 ? View.VISIBLE : View.GONE);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        rows.clear();
        binding = null;
    }
}
