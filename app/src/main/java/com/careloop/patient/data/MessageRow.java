package com.careloop.patient.data;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

@Entity(tableName = "messages")
public class MessageRow {
    @PrimaryKey @NonNull public String id = "";
    @ColumnInfo(name = "created_at_ms") public long createdAtMs;
    public boolean read;
    @NonNull public byte[] body = new byte[0];   // sealed message JSON as received
}
