package com.careloop.patient.ui.you;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.fragment.NavHostFragment;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.careloop.patient.BuildConfig;
import com.careloop.patient.Prefs;
import com.careloop.patient.R;
import com.careloop.patient.ui.Nav;
import com.careloop.patient.core.plan.CarePlan;
import com.careloop.patient.databinding.FragmentYouBinding;
import com.careloop.patient.debugtools.DemoSeeder;
import com.careloop.patient.ui.Appearance;
import com.careloop.patient.ui.Format;
import com.careloop.patient.ui.Links;

/** Profile, what is shared and until when, notification settings, and Stop sharing. */
public class YouFragment extends Fragment {
    private FragmentYouBinding binding;
    private YouViewModel vm;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentYouBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        vm = new ViewModelProvider(this).get(YouViewModel.class);
        binding.openHc.setOnClickListener(v -> Links.openHealthConnect(this));
        binding.profileEdit.setOnClickListener(v -> NavHostFragment.findNavController(this).navigate(R.id.profileEditFragment));
        com.careloop.patient.CareLoopApp.CHANGED.observe(getViewLifecycleOwner(), t -> vm.load());
        binding.openPolicy.setOnClickListener(v ->
                startActivity(new android.content.Intent(requireContext(), com.careloop.patient.PermissionsRationaleActivity.class)));
        binding.openNotifications.setOnClickListener(v -> Links.notificationSettings(this));
        binding.stopSharing.setOnClickListener(v -> confirmStop());
        bindAppearance();
        binding.debugTools.setVisibility(DemoSeeder.isAvailable() ? View.VISIBLE : View.GONE);
        binding.debugTools.setOnClickListener(v -> NavHostFragment.findNavController(this).navigate(R.id.debugToolsFragment));
        // Debug and staging builds only (the release stub says no): the phone's own movement tools.
        binding.phoneTools.setVisibility(com.careloop.patient.debugtools.PhoneWatch.isAvailable(requireContext())
                ? View.VISIBLE : View.GONE);
        binding.phoneTools.setOnClickListener(v -> com.careloop.patient.debugtools.PhoneWatch.open(requireContext()));
        binding.youVersion.setText(getString(R.string.you_version, BuildConfig.VERSION_NAME, BuildConfig.API_MODE));
        vm.plan().observe(getViewLifecycleOwner(), this::render);
        vm.stopping().observe(getViewLifecycleOwner(), busy -> {
            binding.stopSharing.setEnabled(busy == null || !busy);
            binding.stopSharing.setText(busy != null && busy ? R.string.you_stop_working : R.string.you_stop_button);
        });
        vm.stopped().observe(getViewLifecycleOwner(), done -> {
            if (done != null && done) Nav.go(this, R.id.action_global_ended);
        });
        vm.load();
    }

    private void render(CarePlan p) {
        if (binding == null || p == null) return;
        binding.profileName.setText(p.patient.displayName());
        String none = getString(R.string.you_none);
        binding.profilePhone.setText(getString(R.string.you_phone, p.patient.phone == null ? none : p.patient.phone));
        binding.profileEmail.setText(getString(R.string.you_email, p.patient.email == null ? none : p.patient.email));
        binding.sharedUntil.setText(sharedUntil(p));
        binding.sharedList.removeAllViews();
        java.util.List<String> items = new java.util.ArrayList<>();
        for (String m : p.metrics()) items.add(Format.metric(requireContext(), m));
        if (p.wantsWatch()) items.add(getString(R.string.you_shared_watch));
        for (String item : items) {
            TextView t = new TextView(requireContext());
            t.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyLarge);
            t.setText(getString(R.string.you_shared_item, item));
            t.setPadding(0, 4, 0, 4);
            binding.sharedList.addView(t);
        }
    }

    /** Who sees the data, and until when: the doctor and the clinic when the plan has them, either one alone, or neither. */
    private String sharedUntil(CarePlan p) {
        String until = Format.shortDate(p.monitoring.endDate);
        boolean doctor = !p.careTeam.doctor.isEmpty();
        boolean clinic = !p.careTeam.hospital.isEmpty();
        if (doctor && clinic) return getString(R.string.you_shared_until, p.careTeam.doctor, p.careTeam.hospital, until);
        if (clinic) return getString(R.string.you_shared_until_clinic, p.careTeam.hospital, until);
        if (doctor) return getString(R.string.you_shared_until_doctor, p.careTeam.doctor, until);
        return getString(R.string.you_shared_until_unset, until);
    }

    private void confirmStop() {
        CarePlan p = vm.plan().getValue();
        boolean team = p != null && p.careTeam.isSet();
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(team ? getString(R.string.you_stop_confirm_title, p.careTeam.doctor)
                        : getString(R.string.you_stop_confirm_title_unset))
                .setMessage(R.string.you_stop_confirm_body)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.you_stop_button, (d, w) -> vm.stopSharing())
                .show();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }

    /** Phone setting, Light or Dark: saved on this phone and applied at once. */
    private void bindAppearance() {
        Prefs prefs = Prefs.get(requireContext());
        String theme = prefs.theme();
        binding.themeToggle.check(Prefs.THEME_LIGHT.equals(theme) ? R.id.theme_light
                : Prefs.THEME_DARK.equals(theme) ? R.id.theme_dark : R.id.theme_system);
        binding.themeToggle.addOnButtonCheckedListener((group, id, checked) -> {
            if (!checked) return;
            String chosen = id == R.id.theme_light ? Prefs.THEME_LIGHT
                    : id == R.id.theme_dark ? Prefs.THEME_DARK : Prefs.THEME_SYSTEM;
            if (chosen.equals(prefs.theme())) return;
            prefs.setTheme(chosen);
            Appearance.apply(chosen);
        });
    }
}
