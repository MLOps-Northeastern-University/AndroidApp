package com.careloop.patient.data;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

/** Small sync values: ETags, the newest message id, when models were last checked. No health data. */
@Entity(tableName = "sync_state")
public class SyncStateRow {
    @PrimaryKey @NonNull public String key = "";
    public String value;
}
