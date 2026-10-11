package com.careloop.patient.data;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

/** An assigned model version and its file in app storage. No health data. */
@Entity(tableName = "models")
public class ModelRow {
    public static final String ACTIVE = "active";
    public static final String PREVIOUS = "previous";
    public static final String DOWNLOADING = "downloading";
    public static final String FAILED = "failed";

    @PrimaryKey @NonNull @ColumnInfo(name = "model_id") public String modelId = "";
    @NonNull @ColumnInfo(name = "pack_id") public String packId = "";
    public int version;
    @NonNull public String status = DOWNLOADING;
    @ColumnInfo(name = "file_path") public String filePath;
    public String sha256;
    public String reason;                       // why it failed, a ModelChecks code
    @NonNull public String assignment = "{}";   // the models entry as received
    @ColumnInfo(name = "switched_at_ms") public long switchedAtMs;
}
