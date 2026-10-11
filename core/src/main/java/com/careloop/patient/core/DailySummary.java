package com.careloop.patient.core;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** One day of recovery data. Null field = no reading that day. */
public final class DailySummary {
    public final LocalDate date;
    public final Long steps;
    public final Double distanceMeters;
    public final Integer restingHr;
    public final boolean restingHrEstimated;
    public final Double spo2AvgPct;
    public final Double spo2MinPct;
    public final Double respRateAvg;
    public final Integer sleepMinutes;
    public final Integer wakeCount;
    public final Double vo2Max;
    public final List<String> sources;   // data-origin package names, sorted, never null
    public final Double weightKg;        // earliest weight of the day (morning weight)
    public final Integer bpSystolic;     // average of the day's readings, rounded
    public final Integer bpDiastolic;    // average of the day's readings, rounded
    public final Integer bpSystolicMax;
    public final Integer bpDiastolicMax;
    public final Integer bpSystolicMin;

    private DailySummary(Builder b) {
        this.date = b.date;
        this.steps = b.steps;
        this.distanceMeters = b.distanceMeters;
        this.restingHr = b.restingHr;
        this.restingHrEstimated = b.restingHrEstimated;
        this.spo2AvgPct = b.spo2AvgPct;
        this.spo2MinPct = b.spo2MinPct;
        this.respRateAvg = b.respRateAvg;
        this.sleepMinutes = b.sleepMinutes;
        this.wakeCount = b.wakeCount;
        this.vo2Max = b.vo2Max;
        List<String> s = new ArrayList<>(b.sources);
        Collections.sort(s);
        this.sources = Collections.unmodifiableList(s);
        this.weightKg = b.weightKg;
        this.bpSystolic = b.bpSystolic;
        this.bpDiastolic = b.bpDiastolic;
        this.bpSystolicMax = b.bpSystolicMax;
        this.bpDiastolicMax = b.bpDiastolicMax;
        this.bpSystolicMin = b.bpSystolicMin;
    }

    public static final class Builder {
        private final LocalDate date;
        private Long steps;
        private Double distanceMeters;
        private Integer restingHr;
        private boolean restingHrEstimated;
        private Double spo2AvgPct;
        private Double spo2MinPct;
        private Double respRateAvg;
        private Integer sleepMinutes;
        private Integer wakeCount;
        private Double vo2Max;
        private final List<String> sources = new ArrayList<>();
        private Double weightKg;
        private Integer bpSystolic;
        private Integer bpDiastolic;
        private Integer bpSystolicMax;
        private Integer bpDiastolicMax;
        private Integer bpSystolicMin;

        public Builder(LocalDate date) {
            if (date == null) throw new IllegalArgumentException("date is null");
            this.date = date;
        }
        public Builder steps(Long v) { steps = v; return this; }
        public Builder distanceMeters(Double v) { distanceMeters = v; return this; }
        public Builder restingHr(Integer v) { restingHr = v; return this; }
        public Builder restingHrEstimated(boolean v) { restingHrEstimated = v; return this; }
        public Builder spo2AvgPct(Double v) { spo2AvgPct = v; return this; }
        public Builder spo2MinPct(Double v) { spo2MinPct = v; return this; }
        public Builder respRateAvg(Double v) { respRateAvg = v; return this; }
        public Builder sleepMinutes(Integer v) { sleepMinutes = v; return this; }
        public Builder wakeCount(Integer v) { wakeCount = v; return this; }
        public Builder vo2Max(Double v) { vo2Max = v; return this; }
        public Builder weightKg(Double v) { weightKg = v; return this; }
        public Builder bpSystolic(Integer v) { bpSystolic = v; return this; }
        public Builder bpDiastolic(Integer v) { bpDiastolic = v; return this; }
        public Builder bpSystolicMax(Integer v) { bpSystolicMax = v; return this; }
        public Builder bpDiastolicMax(Integer v) { bpDiastolicMax = v; return this; }
        public Builder bpSystolicMin(Integer v) { bpSystolicMin = v; return this; }
        public Builder addSource(String pkg) {
            if (pkg != null && !pkg.isEmpty() && !sources.contains(pkg)) sources.add(pkg);
            return this;
        }
        public DailySummary build() { return new DailySummary(this); }
    }
}
