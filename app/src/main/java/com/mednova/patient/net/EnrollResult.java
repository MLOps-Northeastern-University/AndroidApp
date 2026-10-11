package com.mednova.patient.net;

import com.mednova.patient.data.CarePlan;

public final class EnrollResult {
    public final String enrollmentId, token;
    public final CarePlan carePlan;

    public EnrollResult(String enrollmentId, String token, CarePlan carePlan) {
        this.enrollmentId = enrollmentId;
        this.token = token;
        this.carePlan = carePlan;
    }
}
