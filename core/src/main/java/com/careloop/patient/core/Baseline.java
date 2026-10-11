package com.careloop.patient.core;

/** Patient's own baseline from the inpatient (ICU) record, delivered in the care plan. */
public final class Baseline {
    public final int restingHr;
    public final int restingHrBand;
    public final double respRate;
    public final double respRateBand;
    public final double spo2;
    public final int stepGoal;

    public Baseline(int restingHr, int restingHrBand, double respRate, double respRateBand,
                    double spo2, int stepGoal) {
        this.restingHr = restingHr;
        this.restingHrBand = restingHrBand;
        this.respRate = respRate;
        this.respRateBand = respRateBand;
        this.spo2 = spo2;
        this.stepGoal = stepGoal;
    }
}
