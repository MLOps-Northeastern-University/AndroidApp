package com.careloop.patient.ui.care;

import android.os.Parcel;

import androidx.annotation.NonNull;

import com.google.android.material.datepicker.CalendarConstraints;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.ZoneOffset;

/** The calendar offers Monday to Friday only: the clinic books appointments on weekdays. */
public final class WeekdaysValidator implements CalendarConstraints.DateValidator {
    public static final Creator<WeekdaysValidator> CREATOR = new Creator<WeekdaysValidator>() {
        @Override public WeekdaysValidator createFromParcel(Parcel in) { return new WeekdaysValidator(); }
        @Override public WeekdaysValidator[] newArray(int size) { return new WeekdaysValidator[size]; }
    };

    /** The picker passes each day as midnight UTC. */
    @Override
    public boolean isValid(long date) {
        DayOfWeek d = Instant.ofEpochMilli(date).atZone(ZoneOffset.UTC).getDayOfWeek();
        return d != DayOfWeek.SATURDAY && d != DayOfWeek.SUNDAY;
    }

    @Override public int describeContents() { return 0; }

    @Override public void writeToParcel(@NonNull Parcel dest, int flags) {}
}
