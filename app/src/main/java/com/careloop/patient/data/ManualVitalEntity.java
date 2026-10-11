package com.careloop.patient.data;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

@Entity(tableName = "manual_vital")
public class ManualVitalEntity {
    @PrimaryKey(autoGenerate = true)
    public long id;
    @NonNull
    public String date = "";
    public long createdAtMs;
    public byte[] payload;

    public ManualVitalEntity() {}
}
