package com.careloop.patient.data;

import androidx.room.Entity;
import androidx.room.PrimaryKey;

@Entity(tableName = "care_plan")
public class CarePlanEntity {
    @PrimaryKey
    public int id = 1;
    public String enrollmentId;
    public String dischargeDate;
    public int windowDays;
    public byte[] payload;

    public CarePlanEntity() {}
}
