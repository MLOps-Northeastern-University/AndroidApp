package com.careloop.patient.core;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class ReminderPlan {
    private ReminderPlan() {}

    public static final String MORNING = "MORNING";
    public static final String MIDDAY = "MIDDAY";
    public static final String EVENING = "EVENING";
    public static final String BEDTIME = "BEDTIME";
    public static final List<String> SLOTS = Collections.unmodifiableList(Arrays.asList(MORNING, MIDDAY, EVENING, BEDTIME));

    public static final class Dose {
        public final int medIndex;
        public final String slot;
        public Dose(int medIndex, String slot) { this.medIndex = medIndex; this.slot = slot; }
    }

    /** Schedule label to slot. Null for "as needed" and interval schedules (no reminder for those). */
    public static String slotFor(String label) {
        if (label == null) return null;
        String l = VoiceAnswerParser.normalize(label);
        if (l.contains("needed") || l.contains("every")) return null;
        if (l.contains("bed")) return BEDTIME;
        if (l.contains("morning")) return MORNING;
        if (l.contains("midday") || l.contains("noon") || l.contains("lunch")) return MIDDAY;
        if (l.contains("evening") || l.contains("night")) return EVENING;
        return null;
    }

    /** Doses due on a date, ordered by slot then medicine. Medicines past endDate are skipped. */
    public static List<Dose> dosesFor(LocalDate date, List<Medication> meds) {
        List<Dose> out = new ArrayList<>();
        for (int i = 0; i < meds.size(); i++) {
            Medication m = meds.get(i);
            if (m.endDate != null && date.isAfter(LocalDate.parse(m.endDate))) continue;
            Set<String> seen = new HashSet<>();
            for (String label : m.schedule) {
                String slot = slotFor(label);
                if (slot != null && seen.add(slot)) out.add(new Dose(i, slot));
            }
        }
        out.sort((a, b) -> {
            int c = Integer.compare(SLOTS.indexOf(a.slot), SLOTS.indexOf(b.slot));
            return c != 0 ? c : Integer.compare(a.medIndex, b.medIndex);
        });
        return out;
    }

    /** Indices of medicines with no reminder slot at all (as needed or interval). */
    public static List<Integer> asNeeded(List<Medication> meds) {
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < meds.size(); i++) {
            boolean any = false;
            for (String label : meds.get(i).schedule) if (slotFor(label) != null) { any = true; break; }
            if (!any) out.add(i);
        }
        return out;
    }
}
