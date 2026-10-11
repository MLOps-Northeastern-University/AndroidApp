package com.careloop.patient.data;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/**
 * Recent readings kept on the phone for a few days: the model's inputs, the Today screen, and a record of
 * which Health Connect items were already queued, so a re-read does not queue them again.
 */
@Entity(tableName = "local_readings", indices = {@Index("time_ms")})
public class LocalReadingRow {
    @PrimaryKey @NonNull @ColumnInfo(name = "client_id") public String clientId = "";
    @NonNull public String metric = "";
    @ColumnInfo(name = "time_ms") public long timeMs;
    @NonNull public byte[] body = new byte[0];   // sealed reading JSON as uploaded
}
