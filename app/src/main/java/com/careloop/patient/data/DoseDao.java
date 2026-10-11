package com.careloop.patient.data;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import java.util.List;

@Dao public interface DoseDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE) long upsert(DoseEntity e);
    @Query("SELECT * FROM dose_log WHERE date = :date AND slot = :slot AND medIndex = :medIndex") DoseEntity findSync(String date, String slot, int medIndex);
    @Query("SELECT * FROM dose_log WHERE date BETWEEN :from AND :to") List<DoseEntity> getRangeSync(String from, String to);
    @Query("SELECT * FROM dose_log WHERE date BETWEEN :from AND :to") LiveData<List<DoseEntity>> observeRange(String from, String to);
    @Query("SELECT * FROM dose_log WHERE uploaded = 0") List<DoseEntity> getPendingSync();
    @Query("UPDATE dose_log SET uploaded = 1 WHERE id IN (:ids) AND updatedAtMs <= :startedMs") void markUploaded(List<Long> ids, long startedMs);
}
