package com.careloop.patient.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class Medication {
    public final String name;
    public final String dose;            // never null, may be empty
    public final List<String> schedule;  // never null, may be empty
    public final String endDate;         // yyyy-MM-dd or null

    public Medication(String name, String dose, List<String> schedule, String endDate) {
        this.name = name;
        this.dose = dose == null ? "" : dose;
        this.schedule = Collections.unmodifiableList(schedule == null ? new ArrayList<>() : new ArrayList<>(schedule));
        this.endDate = endDate;
    }
}
