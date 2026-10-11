package com.careloop.patient.data;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

/** A request to the care team. request_id stays null until the API has it. */
@Entity(tableName = "requests")
public class RequestRow {
    @PrimaryKey @NonNull @ColumnInfo(name = "client_id") public String clientId = "";
    @ColumnInfo(name = "request_id") public String requestId;
    @ColumnInfo(name = "created_at_ms") public long createdAtMs;
    @NonNull public byte[] body = new byte[0];   // sealed: type, reason, preferred_times, status, note, ...
}
