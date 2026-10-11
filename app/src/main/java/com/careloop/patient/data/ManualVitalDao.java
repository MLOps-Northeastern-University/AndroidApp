package com.careloop.patient.data;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;

import java.util.List;

@Dao public interface ManualVitalDao {
    @Insert long insert(ManualVitalEntity e);
    @Query("SELECT * FROM manual_vital WHERE date = :date ORDER BY createdAtMs ASC") List<ManualVitalEntity> getOnDateSync(String date);
    @Query("SELECT * FROM manual_vital WHERE date >= :from ORDER BY createdAtMs ASC") LiveData<List<ManualVitalEntity>> observeSince(String from);
}
