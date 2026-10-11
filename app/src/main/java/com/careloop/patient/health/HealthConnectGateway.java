package com.careloop.patient.health;

import android.content.Context;
import android.content.pm.PackageManager;
import android.health.connect.AggregateRecordsRequest;
import android.health.connect.AggregateRecordsResponse;
import android.health.connect.HealthConnectManager;
import android.health.connect.ReadMedicalResourcesInitialRequest;
import android.health.connect.ReadMedicalResourcesPageRequest;
import android.health.connect.ReadMedicalResourcesRequest;
import android.health.connect.ReadMedicalResourcesResponse;
import android.health.connect.ReadRecordsRequestUsingFilters;
import android.health.connect.ReadRecordsResponse;
import android.health.connect.TimeInstantRangeFilter;
import android.health.connect.datatypes.DataOrigin;
import android.health.connect.datatypes.DistanceRecord;
import android.health.connect.datatypes.InstantRecord;
import android.health.connect.datatypes.IntervalRecord;
import android.health.connect.datatypes.MedicalResource;
import android.health.connect.datatypes.Record;
import android.health.connect.datatypes.StepsRecord;
import android.health.connect.datatypes.units.Length;
import android.util.Log;

import com.careloop.patient.Config;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

public final class HealthConnectGateway {
    private static final int PAGE_SIZE = 1000;
    private static final int MAX_PAGES = 20;
    private static final long TIMEOUT_S = 30L;

    public static final class StepsTotal {
        public final Long count;
        public final List<String> origins;
        StepsTotal(Long count, List<String> origins) { this.count = count; this.origins = origins; }
    }

    private final Context app;
    private final HealthConnectManager manager;

    public HealthConnectGateway(Context ctx) {
        this.app = ctx.getApplicationContext();
        this.manager = app.getSystemService(HealthConnectManager.class);
    }

    public boolean isAvailable() { return manager != null; }

    public boolean hasPermission(String permission) {
        return app.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }

    private static TimeInstantRangeFilter range(Instant start, Instant end) {
        return new TimeInstantRangeFilter.Builder().setStartTime(start).setEndTime(end).build();
    }

    /** Health Connect deduplicates phone + watch steps in aggregates. Never sum raw StepsRecords. */
    public StepsTotal sumSteps(Instant start, Instant end) {
        if (!hasPermission(HealthPerms.READ_STEPS)) return null;
        AggregateRecordsRequest<Long> req = new AggregateRecordsRequest.Builder<Long>(range(start, end))
                .addAggregationType(StepsRecord.STEPS_COUNT_TOTAL).build();
        AggregateRecordsResponse<Long> resp = HcAwait.<AggregateRecordsResponse<Long>>await(
                (ex, cb) -> manager.aggregate(req, ex, cb), TIMEOUT_S);
        List<String> origins = new ArrayList<>();
        Set<DataOrigin> set = resp.getDataOrigins(StepsRecord.STEPS_COUNT_TOTAL);
        if (set != null) for (DataOrigin o : set) origins.add(o.getPackageName());
        return new StepsTotal(resp.get(StepsRecord.STEPS_COUNT_TOTAL), origins);
    }

    public Double sumDistanceMeters(Instant start, Instant end) {
        if (!hasPermission(HealthPerms.READ_DISTANCE)) return null;
        AggregateRecordsRequest<Length> req = new AggregateRecordsRequest.Builder<Length>(range(start, end))
                .addAggregationType(DistanceRecord.DISTANCE_TOTAL).build();
        AggregateRecordsResponse<Length> resp = HcAwait.<AggregateRecordsResponse<Length>>await(
                (ex, cb) -> manager.aggregate(req, ex, cb), TIMEOUT_S);
        Length l = resp.get(DistanceRecord.DISTANCE_TOTAL);
        return l == null ? null : l.getInMeters();
    }

    /** All records of a type in [start, end), following page tokens. */
    public <T extends Record> List<T> readAll(Class<T> type, String permission, Instant start, Instant end) {
        if (!hasPermission(permission)) throw new HealthReadException(HealthReadException.NO_PERMISSION, null);
        List<T> out = new ArrayList<>();
        long pageToken = -1L;
        for (int page = 0; page < MAX_PAGES; page++) {
            ReadRecordsRequestUsingFilters.Builder<T> b = new ReadRecordsRequestUsingFilters.Builder<>(type)
                    .setTimeRangeFilter(range(start, end))
                    .setPageSize(PAGE_SIZE);
            if (pageToken != -1L) b.setPageToken(pageToken);
            ReadRecordsRequestUsingFilters<T> req = b.build();
            ReadRecordsResponse<T> resp = HcAwait.<ReadRecordsResponse<T>>await(
                    (ex, cb) -> manager.readRecords(req, ex, cb), TIMEOUT_S);
            out.addAll(resp.getRecords());
            pageToken = resp.getNextPageToken();
            if (pageToken == -1L) break;
        }
        return out;
    }

    /** End time of the newest record of a type since `since`. Null when none or not permitted. */
    public <T extends Record> Instant latestRecordTime(Class<T> type, String permission, Instant since) {
        if (!hasPermission(permission)) return null;
        Instant now = Instant.now();
        if (!now.isAfter(since)) return null;
        ReadRecordsRequestUsingFilters<T> req = new ReadRecordsRequestUsingFilters.Builder<>(type)
                .setTimeRangeFilter(range(since, now))
                .setPageSize(1)
                .setAscending(false)
                .build();
        ReadRecordsResponse<T> resp = HcAwait.<ReadRecordsResponse<T>>await(
                (ex, cb) -> manager.readRecords(req, ex, cb), TIMEOUT_S);
        if (resp.getRecords().isEmpty()) return null;
        return recordTime(resp.getRecords().get(0));
    }

    /** Origin package of the newest record of a type since `since`, or null. */
    public <T extends Record> String latestRecordOrigin(Class<T> type, String permission, Instant since) {
        if (!hasPermission(permission)) return null;
        Instant now = Instant.now();
        if (!now.isAfter(since)) return null;
        ReadRecordsRequestUsingFilters<T> req = new ReadRecordsRequestUsingFilters.Builder<>(type)
                .setTimeRangeFilter(range(since, now))
                .setPageSize(1)
                .setAscending(false)
                .build();
        ReadRecordsResponse<T> resp = HcAwait.<ReadRecordsResponse<T>>await(
                (ex, cb) -> manager.readRecords(req, ex, cb), TIMEOUT_S);
        return resp.getRecords().isEmpty() ? null : origin(resp.getRecords().get(0));
    }

    public static Instant recordTime(Record r) {
        if (r instanceof IntervalRecord) return ((IntervalRecord) r).getEndTime();
        if (r instanceof InstantRecord) return ((InstantRecord) r).getTime();
        return null;
    }

    /** FHIR JSON strings for discharge medications. Empty when unsupported, not granted, or none written. */
    public List<String> readMedicationFhirJson() {
        if (!hasPermission(HealthPerms.READ_MEDICAL_DATA_MEDICATIONS)) return Collections.emptyList();
        List<String> out = new ArrayList<>();
        try {
            ReadMedicalResourcesRequest req = new ReadMedicalResourcesInitialRequest.Builder(
                    MedicalResource.MEDICAL_RESOURCE_TYPE_MEDICATIONS).build();
            for (int page = 0; page < MAX_PAGES; page++) {
                final ReadMedicalResourcesRequest current = req;
                ReadMedicalResourcesResponse resp = HcAwait.<ReadMedicalResourcesResponse>await(
                        (ex, cb) -> manager.readMedicalResources(current, ex, cb), TIMEOUT_S);
                for (MedicalResource r : resp.getMedicalResources()) out.add(r.getFhirResource().getData());
                String next = resp.getNextPageToken();
                if (next == null || next.isEmpty()) break;
                req = new ReadMedicalResourcesPageRequest.Builder(next).build();
            }
        } catch (UnsupportedOperationException | HealthReadException e) {
            Log.w(Config.TAG, "medical records unavailable: " + e.getClass().getSimpleName());
        }
        return out;
    }

    public static String origin(Record r) {
        return r.getMetadata().getDataOrigin().getPackageName();
    }
}
