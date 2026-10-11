package com.careloop.patient.data;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

@Entity(tableName = "dose_log", indices = {@Index(value = {"date", "slot", "medIndex"}, unique = true)})
public class DoseEntity {
    @PrimaryKey(autoGenerate = true)
    public long id;
    @NonNull
    public String doseId = "";
    @NonNull
    public String date = "";
    @NonNull
    public String slot = "";
    public int medIndex;
    public int status;
    public long updatedAtMs;
    public boolean uploaded;
    public byte[] payload;

    public DoseEntity() {}
}
