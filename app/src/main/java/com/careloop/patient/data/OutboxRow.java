package com.careloop.patient.data;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/** An item waiting to be sent. Removed when the API accepts or rejects it. */
@Entity(tableName = "outbox", indices = {@Index(value = "client_id", unique = true), @Index("type")})
public class OutboxRow {
    @PrimaryKey(autoGenerate = true) public long id;
    @NonNull @ColumnInfo(name = "client_id") public String clientId = "";
    @NonNull public String type = "";
    @ColumnInfo(name = "created_at_ms") public long createdAtMs;
    public int tries;
    @NonNull public byte[] body = new byte[0];   // sealed JSON, the item exactly as it will be sent
}
