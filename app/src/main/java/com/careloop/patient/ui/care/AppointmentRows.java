package com.careloop.patient.ui.care;

import android.content.Intent;
import android.net.Uri;
import android.provider.CalendarContract;
import android.view.View;

import androidx.fragment.app.Fragment;

import com.google.android.material.snackbar.Snackbar;
import com.careloop.patient.R;
import com.careloop.patient.core.plan.Appointment;
import com.careloop.patient.databinding.ItemAppointmentBinding;
import com.careloop.patient.ui.Format;
import com.careloop.patient.ui.Links;

/** One appointment with Join video and Add to calendar. Used on Care and on Today. */
public final class AppointmentRows {
    private AppointmentRows() {}

    public static void bind(Fragment f, ItemAppointmentBinding b, Appointment a, String doctor) {
        b.apptWhen.setText(Format.dateTime(a.start));
        String with = a.with == null ? doctor : a.with;
        b.apptWhat.setText(f.getString(a.isVideo() ? R.string.appt_video : R.string.appt_in_person, with));
        String where = a.isVideo() ? null : a.location;
        if ("requested".equals(a.status)) {
            String req = f.getString(R.string.appt_requested);
            where = where == null ? req : where + " · " + req;
        }
        b.apptWhere.setVisibility(where == null ? View.GONE : View.VISIBLE);
        b.apptWhere.setText(where);
        b.apptJoin.setVisibility(a.isVideo() ? View.VISIBLE : View.GONE);
        b.apptJoin.setOnClickListener(v -> {
            Uri u = Uri.parse(a.videoUrl);
            if ("https".equalsIgnoreCase(u.getScheme())) Links.open(f, u);
        });
        b.apptCalendar.setOnClickListener(v -> addToCalendar(f, b.getRoot(), a, with));
    }

    /** ACTION_INSERT: the calendar app adds the event, so no calendar permission is needed. */
    static void addToCalendar(Fragment f, View anchor, Appointment a, String with) {
        Intent i = new Intent(Intent.ACTION_INSERT)
                .setData(CalendarContract.Events.CONTENT_URI)
                .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, a.start.toEpochMilli())
                .putExtra(CalendarContract.Events.TITLE, f.getString(R.string.appt_calendar_title, with));
        if (a.end != null) i.putExtra(CalendarContract.EXTRA_EVENT_END_TIME, a.end.toEpochMilli());
        if (a.isVideo()) i.putExtra(CalendarContract.Events.DESCRIPTION, a.videoUrl);
        else if (a.location != null) i.putExtra(CalendarContract.Events.EVENT_LOCATION, a.location);
        if (!Links.tryStart(f, i)) Snackbar.make(anchor, R.string.appt_no_calendar, Snackbar.LENGTH_SHORT).show();
    }
}
