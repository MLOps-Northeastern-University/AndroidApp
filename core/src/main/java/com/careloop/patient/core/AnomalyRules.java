package com.careloop.patient.core;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class AnomalyRules {
    private AnomalyRules() {}

    public static List<Finding> evaluate(List<DailySummary> days, Baseline b, LocalDate today) {
        Map<LocalDate, DailySummary> byDate = new HashMap<>();
        for (DailySummary d : days) if (d != null) byDate.put(d.date, d);
        List<Finding> out = new ArrayList<>();
        DailySummary t = byDate.get(today);

        Integer r0 = rhr(byDate, today.minusDays(2));
        Integer r1 = rhr(byDate, today.minusDays(1));
        Integer r2 = rhr(byDate, today);
        Long s0 = steps(byDate, today.minusDays(3));
        Long s1 = steps(byDate, today.minusDays(2));
        Long s2 = steps(byDate, today.minusDays(1));
        if (r0 != null && r1 != null && r2 != null && s0 != null && s1 != null && s2 != null
                && r0 < r1 && r1 < r2 && (r2 - r0) >= 5 && s0 > s1 && s1 > s2) {
            out.add(new Finding(today, Finding.RHR_UP_STEPS_DOWN, Finding.WATCH, r2 - r0,
                    "Resting HR " + r0 + " to " + r2 + " bpm over 3 days; steps " + s0 + " to " + s2));
        }

        if (r2 != null && r2 > b.restingHr + b.restingHrBand) {
            out.add(new Finding(today, Finding.RHR_ABOVE_BASELINE, Finding.WATCH, r2 - b.restingHr,
                    "Resting HR " + r2 + " bpm vs ICU baseline " + b.restingHr));
        }

        if (t != null && t.respRateAvg != null && t.respRateAvg > b.respRate + b.respRateBand) {
            out.add(new Finding(today, Finding.RR_ABOVE_BASELINE, Finding.WATCH, t.respRateAvg - b.respRate,
                    "Overnight breathing rate " + fmt1(t.respRateAvg) + "/min vs ICU baseline " + fmt1(b.respRate)));
        }

        if (t != null && t.spo2MinPct != null && t.spo2MinPct < 92.0) {
            int sev = t.spo2MinPct < 90.0 ? Finding.ALERT : Finding.WATCH;
            out.add(new Finding(today, Finding.SPO2_LOW_NIGHT, sev, t.spo2MinPct,
                    "Overnight blood oxygen low of " + fmt1(t.spo2MinPct) + "%"));
        }

        Long m1 = steps(byDate, today.minusDays(1));
        Long m2 = steps(byDate, today.minusDays(2));
        Long m3 = steps(byDate, today.minusDays(3));
        if (m1 != null && m2 != null && m3 != null
                && m1 < b.stepGoal && m2 < b.stepGoal && m3 < b.stepGoal) {
            out.add(new Finding(today, Finding.STEP_GOAL_MISSED_3D, Finding.INFO, b.stepGoal - m1,
                    "Step goal " + b.stepGoal + " missed 3 days running"));
        }

        if (t != null && t.wakeCount != null && t.wakeCount >= 6) {
            out.add(new Finding(today, Finding.SLEEP_FRAGMENTED, Finding.INFO, t.wakeCount,
                    t.wakeCount + " wake-ups last night"));
        }
        // 7. Weight gain. 0.9 kg is about 2 lb (one day); 2.3 kg is about 5 lb (one week).
        Double w0 = weight(byDate, today);
        Double w1 = weight(byDate, today.minusDays(1));
        Double w7 = weight(byDate, today.minusDays(7));
        if (w0 != null) {
            if (w1 != null && w0 - w1 >= 0.9) {
                out.add(new Finding(today, Finding.WEIGHT_GAIN, Finding.WATCH, w0 - w1,
                        "Weight up " + fmt1(w0 - w1) + " kg in 1 day"));
            } else if (w7 != null && w0 - w7 >= 2.3) {
                out.add(new Finding(today, Finding.WEIGHT_GAIN, Finding.WATCH, w0 - w7,
                        "Weight up " + fmt1(w0 - w7) + " kg in 7 days"));
            }
        }

        // 8. Very high blood pressure (above 180 systolic and/or above 120 diastolic).
        if (t != null && ((t.bpSystolicMax != null && t.bpSystolicMax > 180)
                || (t.bpDiastolicMax != null && t.bpDiastolicMax > 120))) {
            int s = t.bpSystolicMax == null ? 0 : t.bpSystolicMax;
            int d = t.bpDiastolicMax == null ? 0 : t.bpDiastolicMax;
            out.add(new Finding(today, Finding.BP_VERY_HIGH, Finding.ALERT, s,
                    "Blood pressure reading up to " + s + "/" + d + " mmHg"));
        }

        // 9. Low blood pressure.
        if (t != null && t.bpSystolicMin != null && t.bpSystolicMin < 90) {
            out.add(new Finding(today, Finding.BP_LOW, Finding.WATCH, t.bpSystolicMin,
                    "Lowest systolic blood pressure " + t.bpSystolicMin + " mmHg"));
        }
        return out;
    }

    private static Integer rhr(Map<LocalDate, DailySummary> m, LocalDate d) {
        DailySummary s = m.get(d);
        return s == null ? null : s.restingHr;
    }

    private static Long steps(Map<LocalDate, DailySummary> m, LocalDate d) {
        DailySummary s = m.get(d);
        return s == null ? null : s.steps;
    }

    private static Double weight(Map<LocalDate, DailySummary> m, LocalDate d) {
        DailySummary s = m.get(d);
        return s == null ? null : s.weightKg;
    }

    private static String fmt1(double v) { return String.format(Locale.ROOT, "%.1f", v); }
}
