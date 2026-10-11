package com.careloop.patient.health;

import android.health.connect.datatypes.BloodGlucoseRecord;
import android.health.connect.datatypes.BloodPressureRecord;
import android.health.connect.datatypes.HeartRateRecord;
import android.health.connect.datatypes.OxygenSaturationRecord;
import android.health.connect.datatypes.Record;
import android.health.connect.datatypes.RespiratoryRateRecord;
import android.health.connect.datatypes.RestingHeartRateRecord;
import android.health.connect.datatypes.SleepSessionRecord;
import android.health.connect.datatypes.WeightRecord;
import android.util.Log;

import com.careloop.patient.Config;
import com.careloop.patient.core.reading.Buckets;
import com.careloop.patient.core.reading.ClientIds;
import com.careloop.patient.core.reading.Metric;
import com.careloop.patient.core.reading.Reading;
import com.careloop.patient.core.reading.SleepStages;
import com.careloop.patient.core.reading.Units;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Turns Health Connect records into contract readings, for the pack metrics only. Sparse values go one by one,
 * heart rate and steps in 15-minute buckets, and sleep as one item per session. Each item's client_id comes
 * from the Health Connect record id or the bucket start, so a re-read gives the same id.
 */
public final class ReadingsCollector {
    /** Dense buckets are read only once they are this old, so a late watch sync is not cut off. */
    static final Duration SETTLE = Duration.ofMinutes(15);

    public static final class Result {
        public final List<Reading> readings = new ArrayList<>();
        public final Set<String> notPermitted = new LinkedHashSet<>();
        /** Metrics read without an error (with or without records). */
        public final Set<String> readable = new LinkedHashSet<>();
        public int failedMetrics;
    }

    private final HealthConnectGateway hc;

    public ReadingsCollector(HealthConnectGateway hc) { this.hc = hc; }

    public Result collect(Collection<String> metrics, Instant since, Instant now) {
        return collect(metrics, since, now, now.minus(SETTLE));
    }

    /**
     * Heart rate and steps buckets up to now, settled or not, for the model's inputs only: they are neither
     * saved nor sent (collect() saves the settled ones). Without them the "last 60 minutes" would hold only
     * the 45 minutes that have settled.
     */
    public Result collectForModel(Collection<String> metrics, Instant since, Instant now) {
        List<String> dense = new ArrayList<>();
        for (String raw : metrics) {
            String m = Metric.normalize(raw);
            if (Metric.HEART_RATE.equals(m) || Metric.STEPS.equals(m)) dense.add(m);
        }
        return collect(dense, since, now, now);
    }

    private Result collect(Collection<String> metrics, Instant since, Instant now, Instant settledBy) {
        Result out = new Result();
        if (!hc.isAvailable()) return out;
        for (String raw : metrics) {
            String metric = Metric.normalize(raw);
            if (!hc.hasPermission(HealthPerms.forMetric(metric))) {
                out.notPermitted.add(metric);
                continue;
            }
            try {
                out.readings.addAll(read(metric, since, now, settledBy));
                out.readable.add(metric);
            } catch (HealthReadException | SecurityException e) {
                out.failedMetrics++;
                Log.w(Config.TAG, "read failed for one metric: " + e.getClass().getSimpleName());
            }
        }
        return out;
    }

    private List<Reading> read(String metric, Instant since, Instant now, Instant settledBy) {
        String perm = HealthPerms.forMetric(metric);
        List<Reading> out = new ArrayList<>();
        switch (metric) {
            case Metric.BLOOD_GLUCOSE:
                for (BloodGlucoseRecord r : hc.readAll(BloodGlucoseRecord.class, perm, since, now)) {
                    out.add(Reading.point(id(metric, r), metric, r.getTime(),
                            Units.mmolPerLToMgDl(r.getLevel().getInMillimolesPerLiter()), meal(r.getRelationToMeal()),
                            HealthConnectGateway.origin(r), Reading.ENTRY_DEVICE));
                }
                break;
            case Metric.BLOOD_PRESSURE:
                for (BloodPressureRecord r : hc.readAll(BloodPressureRecord.class, perm, since, now)) {
                    out.add(Reading.bloodPressure(id(metric, r), r.getTime(),
                            (int) Math.round(r.getSystolic().getInMillimetersOfMercury()),
                            (int) Math.round(r.getDiastolic().getInMillimetersOfMercury()),
                            HealthConnectGateway.origin(r), Reading.ENTRY_DEVICE));
                }
                break;
            case Metric.WEIGHT:
                for (WeightRecord r : hc.readAll(WeightRecord.class, perm, since, now)) {
                    out.add(Reading.point(id(metric, r), metric, r.getTime(), Units.round1(r.getWeight().getInGrams() / 1000.0),
                            null, HealthConnectGateway.origin(r), Reading.ENTRY_DEVICE));
                }
                break;
            case Metric.OXYGEN_SATURATION:
                for (OxygenSaturationRecord r : hc.readAll(OxygenSaturationRecord.class, perm, since, now)) {
                    out.add(Reading.point(id(metric, r), metric, r.getTime(), Units.round1(r.getPercentage().getValue()),
                            null, HealthConnectGateway.origin(r), Reading.ENTRY_DEVICE));
                }
                break;
            case Metric.RESTING_HEART_RATE:
                for (RestingHeartRateRecord r : hc.readAll(RestingHeartRateRecord.class, perm, since, now)) {
                    out.add(Reading.point(id(metric, r), metric, r.getTime(), r.getBeatsPerMinute(), null,
                            HealthConnectGateway.origin(r), Reading.ENTRY_DEVICE));
                }
                break;
            case Metric.RESPIRATORY_RATE:
                for (RespiratoryRateRecord r : hc.readAll(RespiratoryRateRecord.class, perm, since, now)) {
                    out.add(Reading.point(id(metric, r), metric, r.getTime(), Units.round1(r.getRate()), null,
                            HealthConnectGateway.origin(r), Reading.ENTRY_DEVICE));
                }
                break;
            case Metric.HEART_RATE: {
                List<Buckets.HrSample> samples = new ArrayList<>();
                for (HeartRateRecord r : hc.readAll(HeartRateRecord.class, perm, Buckets.start(since), now)) {
                    String src = HealthConnectGateway.origin(r);
                    for (HeartRateRecord.HeartRateSample s : r.getSamples()) {
                        samples.add(new Buckets.HrSample(s.getTime(), s.getBeatsPerMinute(), src));
                    }
                }
                out.addAll(Buckets.heartRate(samples, settledBy));
                break;
            }
            case Metric.STEPS:
                for (HealthConnectGateway.StepsBucket b : hc.stepsBuckets(Buckets.start(since), Buckets.start(now), Buckets.SIZE)) {
                    Reading r = Buckets.steps(b.start, b.end, b.steps, b.source, settledBy);
                    if (r != null) out.add(r);
                }
                break;
            case Metric.SLEEP_SESSION:
                for (SleepSessionRecord r : hc.readAll(SleepSessionRecord.class, perm, since, now)) {
                    if (r.getEndTime().isAfter(now)) continue;   // still asleep
                    List<SleepStages.Segment> segs = new ArrayList<>();
                    for (SleepSessionRecord.Stage st : r.getStages()) {
                        segs.add(new SleepStages.Segment(st.getStartTime().getEpochSecond(), st.getEndTime().getEpochSecond(),
                                stage(st.getType())));
                    }
                    SleepStages stages = SleepStages.compute(r.getStartTime().getEpochSecond(), r.getEndTime().getEpochSecond(), segs);
                    out.add(Reading.sleepSession(id(metric, r), r.getStartTime(), r.getEndTime(), stages,
                            HealthConnectGateway.origin(r)));
                }
                break;
            default:
                break;
        }
        return out;
    }

    private static String id(String metric, Record r) {
        return ClientIds.forDevice(metric, r.getMetadata().getId());
    }

    /** Health Connect's meal relation as the contract's "meal" value, or null when unknown. */
    static String meal(int relation) {
        switch (relation) {
            case BloodGlucoseRecord.RelationToMealType.RELATION_TO_MEAL_FASTING: return "fasting";
            case BloodGlucoseRecord.RelationToMealType.RELATION_TO_MEAL_BEFORE_MEAL: return "before_meal";
            case BloodGlucoseRecord.RelationToMealType.RELATION_TO_MEAL_AFTER_MEAL: return "after_meal";
            case BloodGlucoseRecord.RelationToMealType.RELATION_TO_MEAL_GENERAL: return "general";
            default: return null;
        }
    }

    private static int stage(int type) {
        switch (type) {
            case SleepSessionRecord.StageType.STAGE_TYPE_SLEEPING_DEEP: return SleepStages.DEEP;
            case SleepSessionRecord.StageType.STAGE_TYPE_SLEEPING_REM: return SleepStages.REM;
            case SleepSessionRecord.StageType.STAGE_TYPE_SLEEPING_LIGHT:
            case SleepSessionRecord.StageType.STAGE_TYPE_SLEEPING: return SleepStages.LIGHT;
            case SleepSessionRecord.StageType.STAGE_TYPE_AWAKE:
            case SleepSessionRecord.StageType.STAGE_TYPE_AWAKE_IN_BED:
            case SleepSessionRecord.StageType.STAGE_TYPE_AWAKE_OUT_OF_BED: return SleepStages.AWAKE;
            default: return SleepStages.UNKNOWN;
        }
    }
}
