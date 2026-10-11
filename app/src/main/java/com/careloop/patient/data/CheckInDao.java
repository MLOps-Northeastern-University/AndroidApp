package com.careloop.patient.data;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;

import java.util.List;

@Dao public interface CheckInDao {
    @Insert long insert(CheckInEntity e);
    @Query("SELECT * FROM check_in WHERE uploaded = 0 ORDER BY id ASC") List<CheckInEntity> getPendingSync();
    @Query("UPDATE check_in SET uploaded = 1 WHERE id IN (:ids)") void markUploaded(List<Long> ids);
    @Query("SELECT COUNT(*) FROM check_in WHERE date = :date") int countOnDateSync(String date);
}
