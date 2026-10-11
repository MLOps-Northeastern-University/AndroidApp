package com.careloop.patient.data;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import java.util.List;

@Dao public interface FindingDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE) long insert(FindingEntity e);   // -1 when it already existed
    @Query("SELECT * FROM finding WHERE uploaded = 0 ORDER BY id ASC") List<FindingEntity> getPendingSync();
    @Query("UPDATE finding SET uploaded = 1 WHERE id IN (:ids)") void markUploaded(List<Long> ids);
}
