package com.careloop.patient.core.plan;

import com.careloop.patient.core.json.Js;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** One medicine in the prescription. The server sends the dose times; the phone never invents them. */
public final class Medicine {
    public final String medicineId;
    public final String name;
    public final String dose;
    public final int timesPerDay;
    public final List<LocalTime> times;
    public final LocalDate startDate;
    public final LocalDate endDate;        // inclusive, null = no end
    public final String instructions;      // may be null

    public Medicine(String medicineId, String name, String dose, int timesPerDay, List<LocalTime> times,
                    LocalDate startDate, LocalDate endDate, String instructions) {
        this.medicineId = medicineId;
        this.name = name == null ? "" : name;
        this.dose = dose == null ? "" : dose;
        this.timesPerDay = timesPerDay;
        List<LocalTime> t = new ArrayList<>(times == null ? Collections.<LocalTime>emptyList() : times);
        Collections.sort(t);
        this.times = Collections.unmodifiableList(t);
        this.startDate = startDate;
        this.endDate = endDate;
        this.instructions = instructions;
    }

    public static Medicine parse(JSONObject o) {
        List<LocalTime> times = new ArrayList<>();
        JSONArray a = Js.arr(o, "times");
        for (int i = 0; i < a.length(); i++) times.add(LocalTime.parse(a.optString(i)));
        return new Medicine(Js.str(o, "medicine_id"), Js.str(o, "name"), Js.str(o, "dose"),
                Js.integer(o, "times_per_day", times.size()), times, Js.date(o, "start_date"), Js.date(o, "end_date"),
                Js.str(o, "instructions"));
    }

    /** True when the medicine is prescribed on this date. */
    public boolean activeOn(LocalDate d) {
        if (startDate != null && d.isBefore(startDate)) return false;
        return endDate == null || !d.isAfter(endDate);
    }
}
