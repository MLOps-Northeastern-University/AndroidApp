package com.careloop.patient.ui.meds;

import android.content.Context;
import android.view.View;

import com.google.android.material.color.MaterialColors;
import com.careloop.patient.CareLoopApp;
import com.careloop.patient.R;
import com.careloop.patient.core.dose.Dose;
import com.careloop.patient.core.plan.Medicine;
import com.careloop.patient.data.LocalStore;
import com.careloop.patient.databinding.ItemDoseBinding;
import com.careloop.patient.meds.Medicines;
import com.careloop.patient.ui.Format;

import java.time.ZoneId;

/** One dose with Taken and Skip. Used on Medicines and on Today. */
public final class DoseRows {
    private DoseRows() {}

    public static void bind(ItemDoseBinding b, LocalStore.DoseEntry e, Medicine m) {
        Context ctx = b.getRoot().getContext();
        b.doseTime.setText(Format.time(e.dose.time));
        b.doseName.setText(m == null ? e.dose.medicineId : m.name);
        String detail = m == null ? "" : m.instructions == null ? m.dose : m.dose + ", " + m.instructions;
        b.doseDetail.setText(detail);

        String status = null;
        int color = MaterialColors.getColor(b.getRoot(), com.google.android.material.R.attr.colorOnSurfaceVariant);
        if (Dose.TAKEN.equals(e.status) && e.recordedAt != null) {
            status = ctx.getString(R.string.dose_status_taken, Format.time(e.recordedAt.atZone(ZoneId.systemDefault()).toLocalTime()));
            color = MaterialColors.getColor(b.getRoot(), com.google.android.material.R.attr.colorPrimary);
        } else if (Dose.SKIPPED.equals(e.status)) {
            status = ctx.getString(R.string.dose_status_skipped);
        } else if (Dose.MISSED.equals(e.status)) {
            status = ctx.getString(R.string.dose_status_missed);
            color = MaterialColors.getColor(b.getRoot(), com.google.android.material.R.attr.colorError);
        }
        b.doseStatus.setVisibility(status == null ? View.GONE : View.VISIBLE);
        b.doseStatus.setText(status);
        b.doseStatus.setTextColor(color);

        // TalkBack: say which dose each button marks, not just "Taken".
        String what = b.doseName.getText() + ", " + Format.time(e.dose.time);
        b.doseTaken.setContentDescription(ctx.getString(R.string.dose_taken_for, what));
        b.doseSkip.setContentDescription(ctx.getString(R.string.dose_skip_for, what));
        b.doseToggle.clearOnButtonCheckedListeners();
        b.doseToggle.clearChecked();
        if (Dose.TAKEN.equals(e.status)) b.doseToggle.check(R.id.dose_taken);
        else if (Dose.SKIPPED.equals(e.status)) b.doseToggle.check(R.id.dose_skip);
        b.doseToggle.addOnButtonCheckedListener((group, id, checked) -> {
            if (!checked) return;
            String next = id == R.id.dose_taken ? Dose.TAKEN : Dose.SKIPPED;
            if (next.equals(e.status)) return;
            Context app = ctx.getApplicationContext();
            String clientId = e.dose.clientId();
            CareLoopApp.io(() -> Medicines.mark(app, clientId, next));
        });
    }
}
