package com.careloop.patient.data;

import android.content.Context;

import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;

import com.careloop.patient.Config;

/** The contract's local tables, plus local_readings (see docs/CONTRACT_NOTES.md). */
@Database(entities = {OutboxRow.class, CarePlanRow.class, ModelRow.class, DoseRow.class, MessageRow.class,
        RequestRow.class, LabRow.class, SyncStateRow.class, LocalReadingRow.class}, version = 1, exportSchema = true)
public abstract class AppDatabase extends RoomDatabase {
    public abstract StoreDao dao();

    private static volatile AppDatabase instance;

    public static AppDatabase get(Context ctx) {
        AppDatabase db = instance;
        if (db == null) {
            synchronized (AppDatabase.class) {
                db = instance;
                if (db == null) {
                    instance = db = Room.databaseBuilder(ctx.getApplicationContext(), AppDatabase.class, Config.DB_NAME)
                            .build();
                }
            }
        }
        return db;
    }

    /** Closes the database and deletes its files. Used only by privacy.Cleanup. */
    public static void closeAndDelete(Context ctx) {
        synchronized (AppDatabase.class) {
            if (instance != null) {
                instance.close();
                instance = null;
            }
            ctx.getApplicationContext().deleteDatabase(Config.DB_NAME);
        }
    }
}
