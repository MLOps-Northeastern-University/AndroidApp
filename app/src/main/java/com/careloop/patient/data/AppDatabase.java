package com.careloop.patient.data;

import android.content.Context;

import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;

import com.careloop.patient.Config;

@Database(entities = {CarePlanEntity.class, DailySummaryEntity.class, FindingEntity.class, CheckInEntity.class,
        DoseEntity.class, ManualVitalEntity.class},
        version = 2, exportSchema = true)
public abstract class AppDatabase extends RoomDatabase {
    private static AppDatabase instance;

    public abstract CarePlanDao carePlanDao();
    public abstract DailySummaryDao dailySummaryDao();
    public abstract FindingDao findingDao();
    public abstract CheckInDao checkInDao();
    public abstract DoseDao doseDao();
    public abstract ManualVitalDao manualVitalDao();

    public static synchronized AppDatabase get(Context ctx) {
        if (instance == null) {
            Context app = ctx.getApplicationContext();
            instance = Room.databaseBuilder(app, AppDatabase.class, Config.DB_NAME)
                    .addMigrations(Migrations.MIGRATION_1_2)
                    .build();
        }
        return instance;
    }

    public static synchronized void closeAndDelete(Context ctx) {
        if (instance != null) {
            if (instance.isOpen()) instance.close();
            instance = null;
        }
        ctx.deleteDatabase(Config.DB_NAME);
    }
}
