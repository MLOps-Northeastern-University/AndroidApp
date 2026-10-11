package com.careloop.patient.core;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;

public final class AdherenceRules {
    private AdherenceRules() {}

    public static final int UNMARKED = 0;
    public static final int TAKEN = 1;
    public static final int GRACE_HOURS = 3;

    public static final class DoseRecord {
        public final LocalDate date;
        public final String slot;
        public final int medIndex;
        public final int status;
        public DoseRecord(LocalDate date, String slot, int medIndex, int status) {
            this.date = date; this.slot = slot; this.medIndex = medIndex; this.status = status;
        }
    }

    static boolean isDue(LocalDate date, String slot, LocalDateTime now, Map<String, LocalTime> slotTimes) {
        return !now.isBefore(date.atTime(slotTimes.get(slot)).plusHours(GRACE_HOURS));
    }

    static boolean taken(LocalDate date, ReminderPlan.Dose d, List<DoseRecord> records) {
        for (DoseRecord r : records) {
            if (r.date.equals(date) && r.slot.equals(d.slot) && r.medIndex == d.medIndex && r.status == TAKEN) return true;
        }
        return false;
    }

    public static int missedCount(LocalDate date, List<ReminderPlan.Dose> expected, List<DoseRecord> records,
                                  LocalDateTime now, Map<String, LocalTime> slotTimes) {
        int missed = 0;
        for (ReminderPlan.Dose d : expected) {
            if (isDue(date, d.slot, now, slotTimes) && !taken(date, d, records)) missed++;
        }
        return missed;
    }

    /** DOSES_MISSED when 2 or more due doses were not marked taken across yesterday and today. */
    public static Finding evaluate(LocalDateTime now, List<ReminderPlan.Dose> expectedYesterday,
                                   List<ReminderPlan.Dose> expectedToday, List<DoseRecord> records,
                                   Map<String, LocalTime> slotTimes) {
        LocalDate today = now.toLocalDate();
        int missed = missedCount(today.minusDays(1), expectedYesterday, records, now, slotTimes)
                + missedCount(today, expectedToday, records, now, slotTimes);
        if (missed < 2) return null;
        return new Finding(today, Finding.DOSES_MISSED, Finding.WATCH, missed,
                missed + " doses not marked taken since yesterday");
    }

    /** Fraction of expected doses marked taken on a date. Null when nothing was expected. */
    public static Double adherence(LocalDate date, List<ReminderPlan.Dose> expected, List<DoseRecord> records) {
        if (expected.isEmpty()) return null;
        int t = 0;
        for (ReminderPlan.Dose d : expected) if (taken(date, d, records)) t++;
        return (double) t / expected.size();
    }
}
