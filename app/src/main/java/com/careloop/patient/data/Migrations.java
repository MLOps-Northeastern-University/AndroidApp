package com.careloop.patient.data;

import androidx.annotation.NonNull;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

/** Room migrations. SQL is copied verbatim from schemas/com.careloop.patient.data.AppDatabase/2.json. */
public final class Migrations {
    private Migrations() {}

    /** v2 adds the medicine dose log and manually entered readings. Existing tables are unchanged. */
    public static final Migration MIGRATION_1_2 = new Migration(1, 2) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase db) {
            db.execSQL("CREATE TABLE IF NOT EXISTS `dose_log` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `doseId` TEXT NOT NULL, `date` TEXT NOT NULL, `slot` TEXT NOT NULL, `medIndex` INTEGER NOT NULL, `status` INTEGER NOT NULL, `updatedAtMs` INTEGER NOT NULL, `uploaded` INTEGER NOT NULL, `payload` BLOB)");
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_dose_log_date_slot_medIndex` ON `dose_log` (`date`, `slot`, `medIndex`)");
            db.execSQL("CREATE TABLE IF NOT EXISTS `manual_vital` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `date` TEXT NOT NULL, `createdAtMs` INTEGER NOT NULL, `payload` BLOB)");
        }
    };
}
