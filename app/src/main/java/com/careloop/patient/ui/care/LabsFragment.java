package com.careloop.patient.ui.care;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;

import com.google.android.material.color.MaterialColors;
import com.careloop.patient.CareLoopApp;
import com.careloop.patient.Config;
import com.careloop.patient.R;
import com.careloop.patient.core.api.LabResult;
import com.careloop.patient.data.LocalStore;
import com.careloop.patient.databinding.FragmentLabsBinding;
import com.careloop.patient.databinding.ItemLabBinding;
import com.careloop.patient.notify.Notifications;
import com.careloop.patient.sync.SyncEngine;
import com.careloop.patient.ui.Format;

import java.text.NumberFormat;
import java.util.List;

/**
 * The lab list (endpoint 11), fetched when this screen opens. Value, unit, range, date, and the care team's
 * flag and note; the app adds no interpretation of its own.
 */
public class LabsFragment extends Fragment {
    private FragmentLabsBinding binding;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentLabsBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        Notifications.cancel(requireContext(), Config.NOTIF_LAB);
        binding.labsRefresh.setOnRefreshListener(this::refresh);
        load();
        refresh();
    }

    private void load() {
        Context app = requireContext().getApplicationContext();
        CareLoopApp.db(() -> {
            List<LabResult> labs = LocalStore.get(app).labs();
            CareLoopApp.main(() -> render(labs));
        });
    }

    private void refresh() {
        if (binding == null) return;
        binding.labsRefresh.setRefreshing(true);
        Context app = requireContext().getApplicationContext();
        CareLoopApp.net(() -> {
            int outcome = SyncEngine.refreshLabs(app);
            CareLoopApp.main(() -> {
                if (binding == null) return;
                binding.labsRefresh.setRefreshing(false);
                binding.labsNote.setVisibility(outcome == SyncEngine.OK ? View.GONE : View.VISIBLE);
                binding.labsNote.setText(R.string.labs_offline);
                if (outcome == SyncEngine.ENDED || outcome == SyncEngine.SIGNED_OUT) CareLoopApp.notifyEnded(app);
                load();
            });
        });
    }

    private void render(List<LabResult> labs) {
        if (binding == null) return;
        binding.labsList.removeAllViews();
        if (labs.isEmpty()) {
            TextView t = new TextView(requireContext());
            t.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyLarge);
            t.setText(R.string.labs_none);
            t.setPadding(0, 24, 0, 0);
            binding.labsList.addView(t);
            return;
        }
        NumberFormat nf = NumberFormat.getNumberInstance();
        nf.setMaximumFractionDigits(2);
        for (LabResult l : labs) {
            ItemLabBinding b = ItemLabBinding.inflate(getLayoutInflater(), binding.labsList, true);
            b.labName.setText(l.testName);
            String value = l.value == null ? "" : nf.format(l.value) + (l.unit == null ? "" : " " + l.unit);
            b.labValue.setText(value);
            b.labRange.setVisibility(l.referenceRange == null ? View.GONE : View.VISIBLE);
            b.labRange.setText(l.referenceRange == null ? null : getString(R.string.lab_range, l.referenceRange));
            b.labDate.setText(l.collectedOn == null ? null : getString(R.string.lab_collected, Format.shortDate(l.collectedOn)));
            b.labNote.setVisibility(l.note == null ? View.GONE : View.VISIBLE);
            b.labNote.setText(l.note);
            flag(b, l.flag);
            b.labReport.setVisibility(l.hasFile ? View.VISIBLE : View.GONE);
            b.labReport.setOnClickListener(v -> NavHostFragment.findNavController(this)
                    .navigate(R.id.labPdfFragment, LabPdfFragment.args(l.id, l.testName)));
        }
    }

    /** Only the flag the care team set: high, low, or normal. */
    private void flag(ItemLabBinding b, String flag) {
        int label;
        int bg;
        int fg;
        if ("high".equals(flag)) {
            label = R.string.lab_flag_high;
            bg = com.google.android.material.R.attr.colorErrorContainer;
            fg = com.google.android.material.R.attr.colorOnErrorContainer;
        } else if ("low".equals(flag)) {
            label = R.string.lab_flag_low;
            bg = com.google.android.material.R.attr.colorTertiaryContainer;
            fg = com.google.android.material.R.attr.colorOnTertiaryContainer;
        } else if ("normal".equals(flag)) {
            label = R.string.lab_flag_normal;
            bg = com.google.android.material.R.attr.colorPrimaryContainer;
            fg = com.google.android.material.R.attr.colorOnPrimaryContainer;
        } else {
            b.labFlag.setVisibility(View.GONE);
            return;
        }
        GradientDrawable pill = new GradientDrawable();
        pill.setCornerRadius(100f);
        pill.setColor(ColorStateList.valueOf(MaterialColors.getColor(b.getRoot(), bg)));
        b.labFlag.setBackground(pill);
        b.labFlag.setTextColor(MaterialColors.getColor(b.getRoot(), fg));
        b.labFlag.setText(label);
        b.labFlag.setVisibility(View.VISIBLE);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
