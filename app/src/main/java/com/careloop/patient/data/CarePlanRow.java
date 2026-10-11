package com.careloop.patient.data;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

/** The last care plan from the API. One row. */
@Entity(tableName = "care_plan")
public class CarePlanRow {
    @PrimaryKey public int id = 1;
    public int version;
    public String etag;
    @ColumnInfo(name = "saved_at_ms") public long savedAtMs;
    @NonNull public byte[] body = new byte[0];   // sealed care plan JSON
}
