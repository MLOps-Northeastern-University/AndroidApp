package com.careloop.patient.data;

import androidx.room.Entity;
import androidx.room.PrimaryKey;

@Entity(tableName = "check_in")
public class CheckInEntity {
    @PrimaryKey(autoGenerate = true)
    public long id;
    public String date;
    public long createdAtMs;
    public int outcome;
    public boolean uploaded;
    public byte[] payload;

    public CheckInEntity() {}
}
