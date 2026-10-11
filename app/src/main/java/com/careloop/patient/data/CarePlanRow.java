package com.careloop.patient.data;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

/**
 * The last care plan from the API (id 1). Row 2 is the plan whose prescription the patient last saw, so the
 * "Your medicines changed" screen can show what changed since then.
 */
@Entity(tableName = "care_plan")
public class CarePlanRow {
    public static final int CURRENT = 1;
    public static final int SEEN = 2;

    @PrimaryKey public int id = CURRENT;
    public int version;
    public String etag;
    @ColumnInfo(name = "saved_at_ms") public long savedAtMs;
    @NonNull public byte[] body = new byte[0];   // sealed care plan JSON
}
