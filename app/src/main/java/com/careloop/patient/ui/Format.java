package com.careloop.patient.ui;

import android.content.Context;
import android.text.format.DateUtils;

import com.careloop.patient.R;
import com.careloop.patient.core.reading.Metric;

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

    /** "Sat, Nov 14, 3:30 PM" for an instant in the phone's zone. */
    public static String dateTime(Instant t) {
        java.time.ZonedDateTime z = t.atZone(ZoneId.systemDefault());
        return dayDate(z.toLocalDate()) + ", " + time(z.toLocalTime());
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
