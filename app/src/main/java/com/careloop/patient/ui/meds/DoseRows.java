package com.careloop.patient.ui.meds;

import android.content.Context;
import android.content.ContextWrapper;
import android.text.format.DateFormat;
import android.view.View;

import androidx.fragment.app.FragmentActivity;

import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.timepicker.MaterialTimePicker;
import com.google.android.material.timepicker.TimeFormat;
import com.careloop.patient.CareLoopApp;
import com.careloop.patient.R;
import com.careloop.patient.core.dose.Dose;
import com.careloop.patient.core.plan.Medicine;
import com.careloop.patient.data.LocalStore;
import com.careloop.patient.databinding.ItemDoseBinding;
import com.careloop.patient.meds.Medicines;
import com.careloop.patient.ui.Format;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;

/**
 * One dose with Taken and Skip, and Change once it is marked. Used on Medicines and on Today. Taken more than
 * LATE after the dose's time asks when it was taken (just now, as planned, or another time), because the server's
 * model reads the time the levodopa went in, not the time the patient remembered to log it.
 */
public final class DoseRows {
    static final Duration LATE = Duration.ofMinutes(30);
    /** Taken more than this before its time asks first: with a tremor, a tap on the wrong dose is easy. */
    static final Duration EARLY = Duration.ofMinutes(60);

    private DoseRows() {}

    public static void bind(ItemDoseBinding b, LocalStore.DoseEntry e, Medicine m) {
        Context ctx = b.getRoot().getContext();
        b.doseTime.setText(Format.time(e.dose.time));
        b.doseName.setText(m == null ? e.dose.medicineId : m.name);
        String detail = m == null ? "" : m.instructions == null ? m.dose : m.dose + ", " + m.instructions;
        b.doseDetail.setText(detail);

        boolean taken = Dose.TAKEN.equals(e.status), skipped = Dose.SKIPPED.equals(e.status);
        String status = null;
        int color = MaterialColors.getColor(b.getRoot(), com.google.android.material.R.attr.colorOnSurfaceVariant);
        if (taken && e.takenAt != null) {
            status = ctx.getString(R.string.dose_status_taken, Format.time(e.takenAt.atZone(ZoneId.systemDefault()).toLocalTime()));
            color = MaterialColors.getColor(b.getRoot(), androidx.appcompat.R.attr.colorPrimary);
        } else if (skipped) {
            status = ctx.getString(R.string.dose_status_skipped);
        } else if (Dose.MISSED.equals(e.status)) {
            status = ctx.getString(R.string.dose_status_missed);
            color = MaterialColors.getColor(b.getRoot(), androidx.appcompat.R.attr.colorError);
        }
        b.doseStatus.setVisibility(status == null ? View.GONE : View.VISIBLE);
        b.doseStatus.setText(status);
        b.doseStatus.setTextColor(color);

        // TalkBack: say which dose each button marks, not just "Taken".
        String what = b.doseName.getText() + ", " + Format.time(e.dose.time);
        b.doseTaken.setContentDescription(ctx.getString(R.string.dose_taken_for, what));
        b.doseSkip.setContentDescription(ctx.getString(R.string.dose_skip_for, what));
        b.doseChange.setContentDescription(ctx.getString(R.string.dose_change_for, what));
        b.doseChange.setVisibility(taken || skipped ? View.VISIBLE : View.GONE);
        b.doseChange.setOnClickListener(v -> change(ctx, e, what));

        b.doseToggle.clearOnButtonCheckedListeners();
        b.doseToggle.clearChecked();
        if (taken) b.doseToggle.check(R.id.dose_taken);
        else if (skipped) b.doseToggle.check(R.id.dose_skip);
        b.doseToggle.addOnButtonCheckedListener((group, id, checked) -> {
            if (!checked) return;
            String next = id == R.id.dose_taken ? Dose.TAKEN : Dose.SKIPPED;
            if (next.equals(e.status)) return;
            boolean late = Instant.now().isAfter(e.dose.scheduledFor.plus(LATE));
            boolean early = Instant.now().isBefore(e.dose.scheduledFor.minus(EARLY));
            if (Dose.TAKEN.equals(next) && (late || early)) {
                // Back as it was until the patient answers; the listener ignores these changes.
                if (skipped) group.check(R.id.dose_skip);
                else group.clearChecked();
                if (late) askWhen(ctx, e, what);
                else confirmEarly(ctx, e);
                return;
            }
            save(ctx, e, next, Instant.now());
        });
    }

    /** Taken late: just now, at the planned time, or another time. */
    private static void askWhen(Context ctx, LocalStore.DoseEntry e, String what) {
        CharSequence[] choices = {
                ctx.getString(R.string.dose_when_now),
                ctx.getString(R.string.dose_when_planned, Format.time(e.dose.time)),
                ctx.getString(R.string.dose_when_other),
        };
        new MaterialAlertDialogBuilder(ctx)
                .setTitle(R.string.dose_when_title)
                .setItems(choices, (d, which) -> {
                    if (which == 0) save(ctx, e, Dose.TAKEN, Instant.now());
                    else if (which == 1) save(ctx, e, Dose.TAKEN, e.dose.scheduledFor);
                    else pickTime(ctx, e, what);
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    /** Taken long before its time: most likely the wrong row, so ask before saving. */
    private static void confirmEarly(Context ctx, LocalStore.DoseEntry e) {
        new MaterialAlertDialogBuilder(ctx)
                .setTitle(ctx.getString(R.string.dose_early_title, Format.time(e.dose.time)))
                .setPositiveButton(R.string.dose_early_yes, (d, w) -> save(ctx, e, Dose.TAKEN, Instant.now()))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    /** A marked dose: a different time (taken), or take the Taken or the Skip back. */
    private static void change(Context ctx, LocalStore.DoseEntry e, String what) {
        boolean taken = Dose.TAKEN.equals(e.status);
        CharSequence[] choices = taken
                ? new CharSequence[] {ctx.getString(R.string.dose_change_time), ctx.getString(R.string.dose_undo_taken)}
                : new CharSequence[] {ctx.getString(R.string.dose_undo_skipped)};
        new MaterialAlertDialogBuilder(ctx)
                .setTitle(what)
                .setItems(choices, (d, which) -> {
                    if (taken && which == 0) pickTime(ctx, e, what);
                    else {
                        Context app = ctx.getApplicationContext();
                        String id = e.dose.clientId();
                        CareLoopApp.io(() -> Medicines.undo(app, id));
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    /** The clock, starting at the time already logged or the planned one. Never later than now. */
    private static void pickTime(Context ctx, LocalStore.DoseEntry e, String what) {
        FragmentActivity activity = activity(ctx);
        if (activity == null) return;
        ZoneId zone = ZoneId.systemDefault();
        LocalTime start = e.takenAt != null ? LocalTime.ofInstant(e.takenAt, zone) : e.dose.time;
        MaterialTimePicker picker = new MaterialTimePicker.Builder()
                .setTimeFormat(DateFormat.is24HourFormat(ctx) ? TimeFormat.CLOCK_24H : TimeFormat.CLOCK_12H)
                .setHour(start.getHour())
                .setMinute(start.getMinute())
                .setTitleText(ctx.getString(R.string.dose_when_pick, what))
                .build();
        picker.addOnPositiveButtonClickListener(v -> {
            LocalDateTime slot = e.dose.date.atTime(e.dose.time);
            LocalDateTime at = e.dose.date.atTime(picker.getHour(), picker.getMinute());
            // A 10 pm dose taken at 12:30 am was taken the next day.
            if (Duration.between(at, slot).toHours() >= 12) at = at.plusDays(1);
            save(ctx, e, Dose.TAKEN, at.atZone(zone).toInstant());
        });
        picker.show(activity.getSupportFragmentManager(), "dose_time");
    }

    /** Before asking about movement after a Taken: the ring fills and the row settles first. */
    private static final long ASK_AFTER_MS = 650L;

    /**
     * Saves the mark. A dose that was waiting and is now Taken then asks how the patient's movement has been (a
     * new time for a dose already taken does not).
     */
    private static void save(Context ctx, LocalStore.DoseEntry e, String status, Instant takenAt) {
        Context app = ctx.getApplicationContext();
        String clientId = e.dose.clientId();
        boolean ask = Dose.TAKEN.equals(status) && e.isPending();
        FragmentActivity activity = activity(ctx);
        CareLoopApp.io(() -> Medicines.mark(app, clientId, status, takenAt));
        if (ask && activity != null) askAboutMovement(activity);
    }

    /** "Dose noted. How has your movement been?" over the screen, a moment after a dose is logged. */
    public static void askAboutMovement(FragmentActivity activity) {
        Instant hour = com.careloop.patient.checkin.QuickCheckIns.hourNow();
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() ->
                com.careloop.patient.ui.checkin.QuickCheckInSheet.offer(activity, hour,
                        com.careloop.patient.core.pack.CheckInResponse.TRIGGER_AFTER_DOSE, null), ASK_AFTER_MS);
    }

    private static FragmentActivity activity(Context ctx) {
        while (ctx instanceof ContextWrapper) {
            if (ctx instanceof FragmentActivity) return (FragmentActivity) ctx;
            ctx = ((ContextWrapper) ctx).getBaseContext();
        }
        return null;
    }
}
