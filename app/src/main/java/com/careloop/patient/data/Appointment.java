package com.careloop.patient.data;

import java.time.ZonedDateTime;

/** A follow-up visit from the care plan. */
public final class Appointment {
    public final String title;
    public final String clinician;   // never null, may be empty
    public final String location;    // never null, may be empty
    public final ZonedDateTime start;
    public final String notes;       // never null, may be empty

    public Appointment(String title, String clinician, String location, ZonedDateTime start, String notes) {
        this.title = title;
        this.clinician = clinician == null ? "" : clinician;
        this.location = location == null ? "" : location;
        this.start = start;
        this.notes = notes == null ? "" : notes;
    }
}
