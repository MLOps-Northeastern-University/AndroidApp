package com.careloop.patient.data;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

@Dao public interface CarePlanDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE) void upsert(CarePlanEntity e);
    @Query("SELECT * FROM care_plan WHERE id = 1") CarePlanEntity getSync();
    @Query("SELECT * FROM care_plan WHERE id = 1") LiveData<CarePlanEntity> observe();
}
