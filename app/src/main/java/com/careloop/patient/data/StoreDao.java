package com.careloop.patient.data;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import androidx.room.Transaction;

import java.util.List;

@Dao
public interface StoreDao {
    // outbox
    @Insert(onConflict = OnConflictStrategy.REPLACE) long putOutbox(OutboxRow r);
    @Insert(onConflict = OnConflictStrategy.REPLACE) void putOutboxAll(List<OutboxRow> rows);
    @Query("SELECT * FROM outbox WHERE type = :type ORDER BY id LIMIT :limit") List<OutboxRow> outbox(String type, int limit);
    @Query("DELETE FROM outbox WHERE id IN (:ids)") int removeOutboxRows(List<Long> ids);
    @Query("SELECT * FROM outbox WHERE id = :id") OutboxRow outboxRow(long id);
    @Query("SELECT COUNT(*) FROM outbox") int outboxCount();
    @Query("SELECT COUNT(*) FROM outbox WHERE type = :type") int outboxCount(String type);
    @Query("SELECT client_id FROM outbox WHERE type = :type") List<String> outboxIds(String type);

    // care plan
    @Insert(onConflict = OnConflictStrategy.REPLACE) void putCarePlan(CarePlanRow r);
    @Query("SELECT * FROM care_plan WHERE id = 1") CarePlanRow carePlan();
    @Query("SELECT * FROM care_plan WHERE id = :id") CarePlanRow carePlanRow(int id);

    // models
    @Insert(onConflict = OnConflictStrategy.REPLACE) void putModel(ModelRow r);
    @Query("SELECT * FROM models WHERE model_id = :modelId") ModelRow model(String modelId);
    @Query("SELECT * FROM models WHERE pack_id = :packId AND status = :status LIMIT 1") ModelRow modelWithStatus(String packId, String status);
    @Query("SELECT * FROM models") List<ModelRow> models();
    @Query("SELECT model_id FROM models WHERE status = 'failed'") List<String> failedModelIds();
    @Query("DELETE FROM models WHERE model_id = :modelId") void deleteModel(String modelId);

    // dose schedule
    @Insert(onConflict = OnConflictStrategy.REPLACE) void putDoses(List<DoseRow> rows);
    @Query("SELECT * FROM dose_schedule WHERE client_id = :clientId") DoseRow dose(String clientId);
    @Query("SELECT * FROM dose_schedule WHERE scheduled_for_ms >= :fromMs AND scheduled_for_ms < :toMs ORDER BY scheduled_for_ms, medicine_id")
    List<DoseRow> doses(long fromMs, long toMs);
    @Query("DELETE FROM dose_schedule WHERE scheduled_for_ms >= :fromMs AND client_id NOT IN (:keep)") void deleteFutureDosesExcept(long fromMs, List<String> keep);
    @Query("DELETE FROM dose_schedule WHERE scheduled_for_ms < :beforeMs") void pruneDoses(long beforeMs);

    // messages
    @Insert(onConflict = OnConflictStrategy.IGNORE) long insertMessage(MessageRow r);
    @Query("SELECT * FROM messages ORDER BY created_at_ms DESC, id DESC") List<MessageRow> messages();
    @Query("SELECT COUNT(*) FROM messages WHERE read = 0") int unreadCount();
    @Query("UPDATE messages SET read = 1 WHERE id = :id") void markRead(String id);
    @Query("UPDATE messages SET read = 1") void markAllRead();
    @Query("DELETE FROM messages WHERE id = :id") void deleteMessage(String id);
    @Insert(onConflict = OnConflictStrategy.REPLACE) void putMessage(MessageRow r);
    @Query("SELECT * FROM messages WHERE id = :id") MessageRow message(String id);

    // requests
    @Insert(onConflict = OnConflictStrategy.REPLACE) void putRequest(RequestRow r);
    @Query("SELECT * FROM requests ORDER BY created_at_ms DESC") List<RequestRow> requests();
    @Query("SELECT * FROM requests WHERE client_id = :clientId") RequestRow request(String clientId);
    @Query("SELECT * FROM requests WHERE request_id = :requestId") RequestRow requestByServerId(String requestId);

    // labs
    @Query("DELETE FROM labs") void clearLabs();
    @Insert(onConflict = OnConflictStrategy.REPLACE) void putLabs(List<LabRow> rows);
    @Query("SELECT * FROM labs ORDER BY collected_on DESC, id DESC") List<LabRow> labs();
    @Transaction default void replaceLabs(List<LabRow> rows) { clearLabs(); putLabs(rows); }

    // sync state
    @Insert(onConflict = OnConflictStrategy.REPLACE) void putState(SyncStateRow r);
    @Query("SELECT value FROM sync_state WHERE key = :key") String state(String key);

    // local readings
    @Insert(onConflict = OnConflictStrategy.IGNORE) List<Long> insertReadings(List<LocalReadingRow> rows);
    @Query("SELECT * FROM local_readings WHERE time_ms >= :fromMs ORDER BY time_ms") List<LocalReadingRow> readingsSince(long fromMs);
    @Query("SELECT client_id FROM local_readings WHERE client_id IN (:clientIds)") List<String> knownReadingIds(List<String> clientIds);
    @Query("DELETE FROM local_readings WHERE time_ms < :beforeMs") void pruneReadings(long beforeMs);
}
