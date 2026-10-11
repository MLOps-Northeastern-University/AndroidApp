package com.careloop.patient.health;

import android.health.connect.datatypes.BloodPressureRecord;
import android.health.connect.datatypes.HeartRateRecord;
import android.health.connect.datatypes.OxygenSaturationRecord;
import android.health.connect.datatypes.RespiratoryRateRecord;
import android.health.connect.datatypes.RestingHeartRateRecord;
import android.health.connect.datatypes.SleepSessionRecord;
import android.health.connect.datatypes.Vo2MaxRecord;
import android.health.connect.datatypes.WeightRecord;
import android.util.Log;

import com.careloop.patient.Config;
import com.careloop.patient.core.DailySummary;
import com.careloop.patient.core.SleepStats;
import com.careloop.patient.core.Stats;
import com.careloop.patient.data.RecoveryRepository;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.TreeSet;

/** Turns one local day of Health Connect records into a DailySummary. */
public final class DailySummaryBuilder {
    private static final Duration FALLBACK_HR_WINDOW = Duration.ofHours(6);
    private static final int MIN_HR_SAMPLES = 30;

    private final HealthConnectGateway hc;
    private final ZoneId zone;
    private final RecoveryRepository repo;   // manual weight and blood pressure entries (v2)

    public DailySummaryBuilder(HealthConnectGateway hc, ZoneId zone, RecoveryRepository repo) {
        this.hc = hc;
        this.zone = zone;
        this.repo = repo;
    }

    private static Instant min(Instant a, Instant b) { return a.isBefore(b) ? a : b; }

    private static void warn(int step, RuntimeException e) {
        int code = e instanceof HealthReadException ? ((HealthReadException) e).code : HealthReadException.NO_PERMISSION;
        Log.w(Config.TAG, "metric " + step + " failed: " + code);
    }

    public DailySummary build(LocalDate date, Instant now) {
        Instant dayStart = ZonedDateTime.of(date, LocalTime.MIDNIGHT, zone).toInstant();
        Instant dayEnd = min(ZonedDateTime.of(date.plusDays(1), LocalTime.MIDNIGHT, zone).toInstant(), now);
        TreeSet<String> origins = new TreeSet<>();
        DailySummary.Builder b = new DailySummary.Builder(date);

        // 1
        try {
            HealthConnectGateway.StepsTotal st = hc.sumSteps(dayStart, dayEnd);
            if (st != null) {
                b.steps(st.count);
                origins.addAll(st.origins);
            }
        } catch (HealthReadException | SecurityException e) {
            warn(1, e);
        }

        // 2
        try {
            b.distanceMeters(hc.sumDistanceMeters(dayStart, dayEnd));
        } catch (HealthReadException | SecurityException e) {
            warn(2, e);
        }

        // 3
        try {
            List<RestingHeartRateRecord> recs = hc.readAll(RestingHeartRateRecord.class,
                    HealthPerms.READ_RESTING_HEART_RATE, dayStart, dayEnd);
            RestingHeartRateRecord latest = null;
            for (RestingHeartRateRecord r : recs) {
                if (latest == null || r.getTime().isAfter(latest.getTime())) latest = r;
            }
            if (latest != null) {
                b.restingHr((int) latest.getBeatsPerMinute());
                origins.add(HealthConnectGateway.origin(latest));
            } else {
                Instant wEnd = min(dayStart.plus(FALLBACK_HR_WINDOW), dayEnd);
                if (wEnd.isAfter(dayStart)) {
                    List<HeartRateRecord> hr = hc.readAll(HeartRateRecord.class,
                            HealthPerms.READ_HEART_RATE, dayStart, wEnd);
                    List<Double> samples = new ArrayList<>();
                    List<String> hrOrigins = new ArrayList<>();
                    for (HeartRateRecord r : hr) {
                        boolean used = false;
                        for (HeartRateRecord.HeartRateSample s : r.getSamples()) {
                            Instant t = s.getTime();
                            if (!t.isBefore(dayStart) && t.isBefore(wEnd)) {
                                samples.add((double) s.getBeatsPerMinute());
                                used = true;
                            }
                        }
                        if (used) hrOrigins.add(HealthConnectGateway.origin(r));
                    }
                    if (samples.size() >= MIN_HR_SAMPLES) {
                        b.restingHr((int) Math.round(Stats.percentile(samples, 10)));
                        b.restingHrEstimated(true);
                        origins.addAll(hrOrigins);
                    }
                }
            }
        } catch (HealthReadException | SecurityException e) {
            warn(3, e);
        }

        // 4
        SleepSessionRecord session = null;
        try {
            Instant readEnd = min(dayStart.plus(Duration.ofHours(14)), now);
            Instant readStart = dayStart.minus(Duration.ofHours(12));
            if (readEnd.isAfter(readStart)) {
                List<SleepSessionRecord> sessions = hc.readAll(SleepSessionRecord.class,
                        HealthPerms.READ_SLEEP, readStart, readEnd);
                Instant keepUntil = dayStart.plus(Duration.ofHours(14));
                long best = -1L;
                for (SleepSessionRecord s : sessions) {
                    Instant end = s.getEndTime();
                    if (end.isBefore(dayStart) || !end.isBefore(keepUntil)) continue;
                    long len = Duration.between(s.getStartTime(), end).getSeconds();
                    if (len > best) {
                        best = len;
                        session = s;
                    }
                }
            }
            if (session != null) {
                List<SleepStats.Segment> segments = new ArrayList<>();
                for (SleepSessionRecord.Stage st : session.getStages()) {
                    segments.add(new SleepStats.Segment(st.getStartTime().getEpochSecond(),
                            st.getEndTime().getEpochSecond(), mapStage(st.getType())));
                }
                SleepStats stats = SleepStats.compute(session.getStartTime().getEpochSecond(),
                        session.getEndTime().getEpochSecond(), segments);
                b.sleepMinutes(stats.asleepMinutes);
                b.wakeCount(stats.wakeCount);
                origins.add(HealthConnectGateway.origin(session));
            }
        } catch (HealthReadException | SecurityException e) {
            warn(4, e);
        }

        // 5
        Instant nightStart;
        Instant nightEnd;
        if (session != null) {
            nightStart = session.getStartTime();
            nightEnd = session.getEndTime();
        } else {
            nightStart = dayStart.minus(Duration.ofHours(2));
            nightEnd = min(dayStart.plus(Duration.ofHours(7)), dayEnd);
        }
        boolean nightOk = nightEnd.isAfter(nightStart);

        // 6
        if (nightOk) {
            try {
                List<RespiratoryRateRecord> rr = hc.readAll(RespiratoryRateRecord.class,
                        HealthPerms.READ_RESPIRATORY_RATE, nightStart, nightEnd);
                List<Double> values = new ArrayList<>();
                for (RespiratoryRateRecord r : rr) {
                    values.add(r.getRate());
                    origins.add(HealthConnectGateway.origin(r));
                }
                b.respRateAvg(Stats.mean(values));
            } catch (HealthReadException | SecurityException e) {
                warn(6, e);
            }
        }

        // 7
        if (nightOk) {
            try {
                List<OxygenSaturationRecord> ox = hc.readAll(OxygenSaturationRecord.class,
                        HealthPerms.READ_OXYGEN_SATURATION, nightStart, nightEnd);
                List<Double> values = new ArrayList<>();
                for (OxygenSaturationRecord r : ox) {
                    values.add(r.getPercentage().getValue());
                    origins.add(HealthConnectGateway.origin(r));
                }
                b.spo2AvgPct(Stats.mean(values));
                b.spo2MinPct(Stats.min(values));
            } catch (HealthReadException | SecurityException e) {
                warn(7, e);
            }
        }

        // 8
        try {
            if (dayEnd.isAfter(dayStart)) {
                List<Vo2MaxRecord> vo = hc.readAll(Vo2MaxRecord.class, HealthPerms.READ_VO2_MAX, dayStart, dayEnd);
                Vo2MaxRecord latest = null;
                for (Vo2MaxRecord r : vo) {
                    if (latest == null || r.getTime().isAfter(latest.getTime())) latest = r;
                }
                if (latest != null) {
                    b.vo2Max(latest.getVo2MillilitersPerMinuteKilogram());
                    origins.add(HealthConnectGateway.origin(latest));
                }
            }
        } catch (HealthReadException | SecurityException e) {
            warn(8, e);
        }

        // Manual readings for this day, shared by steps 10 and 11.
        List<RecoveryRepository.ManualVital> manual = new ArrayList<>();
        try {
            manual = repo.getManualVitalsSync(date);
        } catch (RuntimeException e) {
            Log.w(Config.TAG, "manual readings unavailable: " + e.getClass().getSimpleName());
        }

        // 10
        try {
            Instant bestAt = null;
            Double bestKg = null;
            String bestOrigin = null;
            if (dayEnd.isAfter(dayStart) && hc.hasPermission(HealthPerms.READ_WEIGHT)) {
                for (WeightRecord r : hc.readAll(WeightRecord.class, HealthPerms.READ_WEIGHT, dayStart, dayEnd)) {
                    if (bestAt == null || r.getTime().isBefore(bestAt)) {
                        bestAt = r.getTime();
                        bestKg = r.getWeight().getInGrams() / 1000.0;
                        bestOrigin = HealthConnectGateway.origin(r);
                    }
                }
            }
            for (RecoveryRepository.ManualVital m : manual) {
                if (m.weightKg == null) continue;
                Instant at = Instant.ofEpochMilli(m.createdAtMs);
                if (bestAt == null || at.isBefore(bestAt)) {
                    bestAt = at;
                    bestKg = m.weightKg;
                    bestOrigin = Config.MANUAL_SOURCE;
                }
            }
            if (bestKg != null) {
                b.weightKg(Math.round(bestKg * 10.0) / 10.0);
                origins.add(bestOrigin);
            }
        } catch (HealthReadException | SecurityException e) {
            warn(10, e);
        }

        // 11
        try {
            List<Integer> sys = new ArrayList<>();
            List<Integer> dia = new ArrayList<>();
            if (dayEnd.isAfter(dayStart) && hc.hasPermission(HealthPerms.READ_BLOOD_PRESSURE)) {
                for (BloodPressureRecord r : hc.readAll(BloodPressureRecord.class, HealthPerms.READ_BLOOD_PRESSURE,
                        dayStart, dayEnd)) {
                    sys.add((int) Math.round(r.getSystolic().getInMillimetersOfMercury()));
                    dia.add((int) Math.round(r.getDiastolic().getInMillimetersOfMercury()));
                    origins.add(HealthConnectGateway.origin(r));
                }
            }
            for (RecoveryRepository.ManualVital m : manual) {
                if (m.sys == null || m.dia == null) continue;
                sys.add(m.sys);
                dia.add(m.dia);
                origins.add(Config.MANUAL_SOURCE);
            }
            if (!sys.isEmpty()) {
                b.bpSystolic((int) Math.round(mean(sys)));
                b.bpDiastolic((int) Math.round(mean(dia)));
                b.bpSystolicMax(Collections.max(sys));
                b.bpDiastolicMax(Collections.max(dia));
                b.bpSystolicMin(Collections.min(sys));
            }
        } catch (HealthReadException | SecurityException e) {
            warn(11, e);
        }

        // 9
        for (String o : origins) b.addSource(o);
        return b.build();
    }

    private static double mean(List<Integer> xs) {
        double sum = 0.0;
        for (int x : xs) sum += x;
        return sum / xs.size();
    }

    static int mapStage(int t) {
        if (t == SleepSessionRecord.StageType.STAGE_TYPE_AWAKE
                || t == SleepSessionRecord.StageType.STAGE_TYPE_AWAKE_IN_BED
                || t == SleepSessionRecord.StageType.STAGE_TYPE_AWAKE_OUT_OF_BED) {
            return SleepStats.STAGE_AWAKE;
        } else if (t == SleepSessionRecord.StageType.STAGE_TYPE_SLEEPING
                || t == SleepSessionRecord.StageType.STAGE_TYPE_SLEEPING_LIGHT
                || t == SleepSessionRecord.StageType.STAGE_TYPE_SLEEPING_DEEP
                || t == SleepSessionRecord.StageType.STAGE_TYPE_SLEEPING_REM) {
            return SleepStats.STAGE_ASLEEP;
        } else {
            return SleepStats.STAGE_UNKNOWN;
        }
    }
}
