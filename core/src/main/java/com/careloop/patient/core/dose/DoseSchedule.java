package com.careloop.patient.core.dose;

import com.careloop.patient.core.plan.Medicine;
import com.careloop.patient.core.plan.Prescription;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Turns the prescription into one dose per medicine per prescribed time per day. */
public final class DoseSchedule {
    private DoseSchedule() {}

    /** The phone keeps this many days of doses ahead (the contract's dose_schedule table). */
    public static final int DAYS_AHEAD = 7;

    /** Doses from {@code from} to {@code to}, both inclusive, ordered by time then medicine id. */
    public static List<Dose> build(Prescription p, LocalDate from, LocalDate to, ZoneId zone) {
        List<Dose> out = new ArrayList<>();
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
            for (Medicine m : p.medicines) {
                if (m.medicineId == null || !m.activeOn(d)) continue;
                for (LocalTime t : m.times) {
                    out.add(new Dose(p.version, m.medicineId, d, t, d.atTime(t).atZone(zone).toInstant()));
                }
            }
        }
        out.sort(Comparator.comparing((Dose x) -> x.scheduledFor).thenComparing(x -> x.medicineId));
        return out;
    }
}
