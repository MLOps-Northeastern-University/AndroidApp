package com.careloop.patient.data;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/** One dose time, built from the prescription. The status is sealed. */
@Entity(tableName = "dose_schedule", indices = {@Index("scheduled_for_ms")})
public class DoseRow {
    @PrimaryKey @NonNull @ColumnInfo(name = "client_id") public String clientId = "";
    @ColumnInfo(name = "prescription_version") public int prescriptionVersion;
    @NonNull @ColumnInfo(name = "medicine_id") public String medicineId = "";
    @NonNull public String date = "";   // yyyy-MM-dd, the patient's local day
    @NonNull public String slot = "";   // HH:mm, the prescribed time
    @ColumnInfo(name = "scheduled_for_ms") public long scheduledForMs;
    @NonNull public byte[] state = new byte[0];   // sealed {"status", "recorded_at"}
}
