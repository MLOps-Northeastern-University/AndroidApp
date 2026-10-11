package com.careloop.patient.health;

import android.content.Context;
import android.content.pm.PackageManager;
import android.health.connect.AggregateRecordsGroupedByDurationResponse;
import android.health.connect.AggregateRecordsRequest;
import android.health.connect.HealthConnectManager;
import android.health.connect.ReadRecordsRequestUsingFilters;
import android.health.connect.ReadRecordsResponse;
import android.health.connect.TimeInstantRangeFilter;
import android.health.connect.datatypes.DataOrigin;
import android.health.connect.datatypes.InstantRecord;
import android.health.connect.datatypes.IntervalRecord;
import android.health.connect.datatypes.Record;
import android.health.connect.datatypes.StepsRecord;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Blocking reads from the platform Health Connect API. Run off the main thread. */
public final class HealthConnectGateway {
    private static final int PAGE_SIZE = 1000;
    private static final int MAX_PAGES = 20;
    private static final long TIMEOUT_S = 30L;

    /** One 15-minute steps total, de-duplicated across phone and watch by Health Connect. */
    public static final class StepsBucket {
        public final Instant start;
        public final Instant end;
        public final long steps;
        public final String source;   // the only app that wrote steps in this bucket, or null
        StepsBucket(Instant start, Instant end, long steps, String source) {
            this.start = start;
            this.end = end;
            this.steps = steps;
            this.source = source;
        }
    }

    private final Context app;
    private final HealthConnectManager manager;

    public HealthConnectGateway(Context ctx) {
        this.app = ctx.getApplicationContext();
        this.manager = app.getSystemService(HealthConnectManager.class);
    }

    public boolean isAvailable() { return manager != null; }

    public boolean hasPermission(String permission) {
        return permission != null && app.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }

    private static TimeInstantRangeFilter range(Instant start, Instant end) {
        return new TimeInstantRangeFilter.Builder().setStartTime(start).setEndTime(end).build();
    }

    /** Steps in 15-minute buckets. Never sum raw StepsRecords: the aggregate removes phone and watch overlap. */
    public List<StepsBucket> stepsBuckets(Instant start, Instant end, Duration size) {
        if (!hasPermission(HealthPerms.forMetric("steps"))) throw new HealthReadException(HealthReadException.NO_PERMISSION, null);
        AggregateRecordsRequest<Long> req = new AggregateRecordsRequest.Builder<Long>(range(start, end))
                .addAggregationType(StepsRecord.STEPS_COUNT_TOTAL).build();
        List<AggregateRecordsGroupedByDurationResponse<Long>> resp =
                HcAwait.<List<AggregateRecordsGroupedByDurationResponse<Long>>>await(
                        (ex, cb) -> manager.aggregateGroupByDuration(req, size, ex, cb), TIMEOUT_S);
        List<StepsBucket> out = new ArrayList<>();
        for (AggregateRecordsGroupedByDurationResponse<Long> g : resp) {
            Long n = g.get(StepsRecord.STEPS_COUNT_TOTAL);
            if (n == null || n <= 0) continue;
            Set<DataOrigin> origins = g.getDataOrigins(StepsRecord.STEPS_COUNT_TOTAL);
            String source = origins != null && origins.size() == 1 ? origins.iterator().next().getPackageName() : null;
            out.add(new StepsBucket(g.getStartTime(), g.getEndTime(), n, source));
        }
        return out;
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

    /** End time of the newest record of a type since {@code since}. Null when none or not permitted. */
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
        return resp.getRecords().isEmpty() ? null : recordTime(resp.getRecords().get(0));
    }

    public static Instant recordTime(Record r) {
        if (r instanceof IntervalRecord) return ((IntervalRecord) r).getEndTime();
        if (r instanceof InstantRecord) return ((InstantRecord) r).getTime();
        return null;
    }

    public static String origin(Record r) {
        return r.getMetadata().getDataOrigin().getPackageName();
    }
}
