package com.careloop.patient.core;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

public final class CheckInQuestions {
    private CheckInQuestions() {}

    public static final String TIRED = "tired";
    public static final String BREATH = "breath";
    public static final String SWELLING = "swelling";
    public static final String DIZZINESS = "dizziness";
    public static final String PAIN = "pain";
    public static final String FEVER = "fever";
    public static final String INCISION = "incision";
    public static final String APPETITE = "appetite";

    /** Display order. Every list returned by forPlan follows this order. */
    public static final List<String> ORDER = Collections.unmodifiableList(Arrays.asList(
            TIRED, BREATH, SWELLING, DIZZINESS, PAIN, FEVER, INCISION, APPETITE));

    public static int maxValue(String id) {
        if (PAIN.equals(id)) return 10;
        if (TIRED.equals(id) || BREATH.equals(id) || DIZZINESS.equals(id) || APPETITE.equals(id)) return 2;
        if (SWELLING.equals(id) || FEVER.equals(id) || INCISION.equals(id)) return 1;
        throw new IllegalArgumentException("unknown question " + id);
    }

    public static List<String> forPlan(String procedureGroup, boolean hasIncision, List<String> configured) {
        Set<String> chosen = new HashSet<>();
        if (configured != null && !configured.isEmpty()) {
            for (String id : configured) if (ORDER.contains(id)) chosen.add(id);
            chosen.add(TIRED);
            chosen.add(BREATH);
        } else {
            chosen.addAll(Arrays.asList(TIRED, BREATH, PAIN, FEVER));
            String g = procedureGroup == null ? "other" : procedureGroup;
            if (g.equals("heart_failure") || g.equals("cardiac_surgery") || g.equals("cardiac_intervention")) {
                chosen.add(SWELLING);
                chosen.add(DIZZINESS);
            }
            if (g.equals("general_surgery") || g.equals("heart_failure")) chosen.add(APPETITE);
        }
        if (hasIncision) chosen.add(INCISION); else chosen.remove(INCISION);
        return ORDER.stream().filter(chosen::contains).collect(Collectors.toList());
    }
}
