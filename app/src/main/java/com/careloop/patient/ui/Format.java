package com.careloop.patient.ui;

import android.content.Context;
import android.text.format.DateUtils;

import com.careloop.patient.R;
import com.careloop.patient.core.plan.CarePlan;
import com.careloop.patient.core.reading.Metric;
import com.careloop.patient.core.watch.WatchConfig;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.Locale;

/** Dates, times, and names as the patient reads them. */
public final class Format {
    private Format() {}

    /** Who prescribed: the prescription's doctor, else the care team's, else null (the Backend sends neither yet). */
    public static String prescriber(CarePlan plan) {
        String by = plan.prescription.prescribedBy;
        if (by != null && !by.isEmpty() && !isAccountId(by)) return by;
        return plan.careTeam.doctor.isEmpty() ? null : plan.careTeam.doctor;
    }

    /**
     * The Backend sends who prescribed as the staff account (a Firebase uid, an email, or dev-staff:email on a
     * laptop), not a name: those read as "your care team" instead.
     */
    private static boolean isAccountId(String s) {
        return s.contains("@") || s.contains(":") || (!s.contains(" ") && s.length() >= 20);
    }

    public static String metric(Context ctx, String metric) {
        switch (Metric.normalize(metric)) {
            case Metric.BLOOD_GLUCOSE: return ctx.getString(R.string.metric_blood_glucose);
            case Metric.BLOOD_PRESSURE: return ctx.getString(R.string.metric_blood_pressure);
            case Metric.WEIGHT: return ctx.getString(R.string.metric_weight);
            case Metric.OXYGEN_SATURATION: return ctx.getString(R.string.metric_oxygen_saturation);
            case Metric.HEART_RATE: return ctx.getString(R.string.metric_heart_rate);
            case Metric.RESTING_HEART_RATE: return ctx.getString(R.string.metric_resting_heart_rate);
            case Metric.STEPS: return ctx.getString(R.string.metric_steps);
            case Metric.RESPIRATORY_RATE: return ctx.getString(R.string.metric_respiratory_rate);
            case Metric.SLEEP_SESSION: return ctx.getString(R.string.metric_sleep_session);
            default: return metric;
        }
    }

    /** "Nov 14" */
    public static String shortDate(LocalDate d) {
        return d.format(DateTimeFormatter.ofPattern("MMM d", Locale.getDefault()));
    }

    /** "Sat, Nov 14" */
    public static String dayDate(LocalDate d) {
        return d.format(DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault()));
    }

    /** "8:00 AM" in the phone's style. */
    public static String time(LocalTime t) {
        return t.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(Locale.getDefault()));
    }

    /** "2 PM and 3 PM" (or "14:00 and 15:00"): the hour that starts at {@code hour}, in the phone's zone and style. */
    public static String hourSpan(Context ctx, Instant hour) {
        DateTimeFormatter f = DateTimeFormatter.ofPattern(android.text.format.DateFormat.is24HourFormat(ctx) ? "HH:mm" : "h a",
                Locale.getDefault());
        java.time.ZonedDateTime start = hour.atZone(ZoneId.systemDefault());
        return ctx.getString(R.string.quick_hour_span, start.format(f), start.plusHours(1).format(f));
    }

    /** "Sat, Nov 14, 3:30 PM" for an instant in the phone's zone. */
    public static String dateTime(Instant t) {
        java.time.ZonedDateTime z = t.atZone(ZoneId.systemDefault());
        return dayDate(z.toLocalDate()) + ", " + time(z.toLocalTime());
    }

    /** Which wrist the watch goes on, in words: "your left wrist", or the side the symptoms affect most. */
    public static String wrist(Context ctx, String wrist) {
        if (WatchConfig.LEFT.equals(wrist)) return ctx.getString(R.string.wrist_left);
        if (WatchConfig.RIGHT.equals(wrist)) return ctx.getString(R.string.wrist_right);
        if (WatchConfig.LEAST_AFFECTED.equals(wrist)) return ctx.getString(R.string.wrist_least_affected);
        return ctx.getString(R.string.wrist_most_affected);
    }

    /** "6 h 40 min", "45 min" */
    public static String duration(Context ctx, int minutes) {
        int m = Math.max(0, minutes);
        if (m < 60) return ctx.getString(R.string.duration_min, m);
        if (m % 60 == 0) return ctx.getString(R.string.duration_h, m / 60);
        return ctx.getString(R.string.duration_h_min, m / 60, m % 60);
    }

    /** "just now", "5 minutes ago" */
    public static CharSequence ago(Context ctx, long epochMs) {
        long now = System.currentTimeMillis();
        if (Math.abs(now - epochMs) < DateUtils.MINUTE_IN_MILLIS) return ctx.getString(R.string.just_now);
        return DateUtils.getRelativeTimeSpanString(epochMs, now, DateUtils.MINUTE_IN_MILLIS);
    }
}
