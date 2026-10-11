package com.careloop.patient.data;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import java.util.List;

@Dao public interface DailySummaryDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE) void upsert(DailySummaryEntity e);
    @Query("SELECT * FROM daily_summary ORDER BY date ASC") LiveData<List<DailySummaryEntity>> observeAll();
    @Query("SELECT * FROM daily_summary WHERE date BETWEEN :from AND :to ORDER BY date ASC") List<DailySummaryEntity> getRangeSync(String from, String to);
    @Query("SELECT * FROM daily_summary WHERE uploaded = 0 ORDER BY date ASC") List<DailySummaryEntity> getPendingSync();
    @Query("UPDATE daily_summary SET uploaded = 1 WHERE date IN (:dates) AND updatedAtMs <= :uploadStartedMs") void markUploaded(List<String> dates, long uploadStartedMs);
}
