package com.careloop.patient.data;

import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

@Entity(tableName = "finding", indices = {@Index(value = {"date", "code"}, unique = true)})
public class FindingEntity {
    @PrimaryKey(autoGenerate = true)
    public long id;
    public String date;
    public String code;
    public int severity;
    public long createdAtMs;
    public boolean uploaded;
    public byte[] payload;

    public FindingEntity() {}
}
