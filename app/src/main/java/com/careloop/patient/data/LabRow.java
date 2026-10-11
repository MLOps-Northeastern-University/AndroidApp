package com.careloop.patient.data;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

/** A lab result from the list. The PDF is never stored here. */
@Entity(tableName = "labs")
public class LabRow {
    @PrimaryKey @NonNull public String id = "";
    @NonNull @ColumnInfo(name = "collected_on") public String collectedOn = "";
    @NonNull public byte[] body = new byte[0];   // sealed lab JSON as received
}
