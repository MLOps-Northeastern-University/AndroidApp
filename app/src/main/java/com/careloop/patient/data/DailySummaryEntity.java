package com.careloop.patient.data;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

@Entity(tableName = "daily_summary")
public class DailySummaryEntity {
    @PrimaryKey
    @NonNull
    public String date = "";
    public long updatedAtMs;
    public boolean uploaded;
    public byte[] payload;

    public DailySummaryEntity() {}
}
