package com.careloop.patient.debugtools;

import android.content.Context;
import android.health.connect.HealthConnectManager;
import android.health.connect.InsertRecordsResponse;
import android.health.connect.TimeInstantRangeFilter;
import android.health.connect.datatypes.BloodPressureRecord;
import android.health.connect.datatypes.DistanceRecord;
import android.health.connect.datatypes.HeartRateRecord;
import android.health.connect.datatypes.Metadata;
import android.health.connect.datatypes.OxygenSaturationRecord;
import android.health.connect.datatypes.Record;
import android.health.connect.datatypes.RespiratoryRateRecord;
import android.health.connect.datatypes.RestingHeartRateRecord;
import android.health.connect.datatypes.SleepSessionRecord;
import android.health.connect.datatypes.StepsRecord;
import android.health.connect.datatypes.Vo2MaxRecord;
import android.health.connect.datatypes.WeightRecord;
import android.health.connect.datatypes.units.Length;
import android.health.connect.datatypes.units.Mass;
import android.health.connect.datatypes.units.Percentage;
import android.health.connect.datatypes.units.Pressure;
import android.util.Log;

import com.careloop.patient.Config;
import com.careloop.patient.health.HcAwait;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Debug builds only. Writes the synthetic "Ayush" week into Health Connect as this app's own
 * records, so the app can be demoed without a watch. Blocking: call on CareLoopApp.io.
 */
public final class DemoSeeder {
    private DemoSeeder() {}

    private static final long TIMEOUT_S = 60L;
    private static final int BATCH = 1000;

    // Fixture index 0..6 maps to today - 6 .. today.
    private static final long[] STEPS = {900, 1800, 2700, 3150, 2900, 2600, 2480};
    private static final int[] RHR = {68, 67, 69, 68, 72, 76, 79};
    private static final double[] RR = {15, 16, 15, 16, 18, 20, 21};
    private static final double[] SPO2_AVG = {96, 96, 95, 96, 95, 94, 94};
    private static final double[] SPO2_MIN = {94, 95, 93, 94, 93, 93, 93};
    private static final int[] SLEEP = {396, 432, 408, 420, 384, 366, 348};
    private static final int[] WAKE = {2, 2, 3, 2, 4, 5, 6};
    private static final Double[] VO2 = {24.0, null, null, null, 22.1, null, 20.4};
    private static final double[] WEIGHT_KG = {82.0, 82.1, 81.9, 82.2, 82.4, 82.8, 83.9};
    private static final int[] BP_SYS = {124, 126, 122, 128, 130, 134, 138};
    private static final int[] BP_DIA = {78, 80, 76, 82, 84, 86, 88};

    private static final List<Class<? extends Record>> TYPES = Arrays.asList(
            StepsRecord.class, DistanceRecord.class, HeartRateRecord.class, RestingHeartRateRecord.class,
            OxygenSaturationRecord.class, RespiratoryRateRecord.class, SleepSessionRecord.class, Vo2MaxRecord.class,
            WeightRecord.class, BloodPressureRecord.class);

    public static boolean isAvailable() { return true; }

    public static String[] writePermissions() {
        return new String[] {
                "android.permission.health.WRITE_STEPS",
                "android.permission.health.WRITE_DISTANCE",
                "android.permission.health.WRITE_HEART_RATE",
                "android.permission.health.WRITE_RESTING_HEART_RATE",
                "android.permission.health.WRITE_OXYGEN_SATURATION",
                "android.permission.health.WRITE_RESPIRATORY_RATE",
                "android.permission.health.WRITE_SLEEP",
                "android.permission.health.WRITE_VO2_MAX",
                "android.permission.health.WRITE_WEIGHT",
                "android.permission.health.WRITE_BLOOD_PRESSURE"
        };
    }

    private static Metadata meta() {
        return new Metadata.Builder().setRecordingMethod(Metadata.RECORDING_METHOD_MANUAL_ENTRY).build();
    }

    public static String seed(Context ctx) {
        HealthConnectManager hc = ctx.getApplicationContext().getSystemService(HealthConnectManager.class);
        if (hc == null) return "Health Connect is not available";
        String removed = remove(ctx);
        if (!"Removed demo readings".equals(removed)) return removed;
        try {
            ZoneId zone = ZoneId.systemDefault();
            Instant now = Instant.now();
            LocalDate today = LocalDate.now(zone);
            List<Record> records = new ArrayList<>();
            for (int i = 0; i < 7; i++) {
                addDay(records, today.minusDays(6 - i), i, zone, now);
            }
            for (int from = 0; from < records.size(); from += BATCH) {
                final List<Record> batch = new ArrayList<>(records.subList(from, Math.min(records.size(), from + BATCH)));
                HcAwait.<InsertRecordsResponse>await((ex, cb) -> hc.insertRecords(batch, ex, cb), TIMEOUT_S);
            }
            Log.i(Config.TAG, "demo seed inserted records: " + records.size());
            return "Seeded 7 days";
        } catch (RuntimeException e) {
            Log.w(Config.TAG, "demo seed failed: " + e.getClass().getSimpleName());
            return String.valueOf(e.getMessage());
        }
    }

    private static void addDay(List<Record> out, LocalDate date, int i, ZoneId zone, Instant now) {
        ZonedDateTime midnight = ZonedDateTime.of(date, LocalTime.MIDNIGHT, zone);

        // Steps: one record per hour, 08:00 to 20:00, only for hours that have ended.
        long perHour = STEPS[i] / 12;
        long stepsUsed = 0L;
        int hoursDone = 0;
        for (int h = 0; h < 12; h++) {
            Instant start = midnight.plusHours(8 + h).toInstant();
            Instant end = midnight.plusHours(9 + h).toInstant();
            if (end.isAfter(now)) break;
            long count = h == 11 ? STEPS[i] - perHour * 11 : perHour;
            out.add(new StepsRecord.Builder(meta(), start, end, count).build());
            stepsUsed += count;
            hoursDone++;
        }

        // Distance: one record over the same hours.
        if (hoursDone > 0) {
            Instant start = midnight.plusHours(8).toInstant();
            Instant end = midnight.plusHours(8 + hoursDone).toInstant();
            out.add(new DistanceRecord.Builder(meta(), start, end, Length.fromMeters(stepsUsed * 0.6)).build());
        }

        // Resting heart rate at 07:00.
        Instant rhrAt = midnight.plusHours(7).toInstant();
        if (!rhrAt.isAfter(now)) {
            out.add(new RestingHeartRateRecord.Builder(meta(), rhrAt, RHR[i]).build());
        }

        // Sleep: from 23:00 the day before, light sleep blocks split by 3-minute wake-ups.
        int asleep = SLEEP[i];
        int wakes = WAKE[i];
        Instant sStart = midnight.minusHours(1).toInstant();
        Instant sEnd = sStart.plus(Duration.ofMinutes(asleep + 3L * wakes));
        if (!sEnd.isAfter(now)) {
            int block = asleep / (wakes + 1);
            List<SleepSessionRecord.Stage> stages = new ArrayList<>();
            Instant t = sStart;
            for (int w = 0; w < wakes; w++) {
                Instant asleepEnd = t.plus(Duration.ofMinutes(block));
                stages.add(new SleepSessionRecord.Stage(t, asleepEnd, SleepSessionRecord.StageType.STAGE_TYPE_SLEEPING_LIGHT));
                Instant awakeEnd = asleepEnd.plus(Duration.ofMinutes(3));
                stages.add(new SleepSessionRecord.Stage(asleepEnd, awakeEnd, SleepSessionRecord.StageType.STAGE_TYPE_AWAKE));
                t = awakeEnd;
            }
            stages.add(new SleepSessionRecord.Stage(t, sEnd, SleepSessionRecord.StageType.STAGE_TYPE_SLEEPING_LIGHT));
            out.add(new SleepSessionRecord.Builder(meta(), sStart, sEnd).setStages(stages).build());

            // Breathing rate and blood oxygen every 30 minutes inside the session.
            int k = 0;
            for (Instant at = sStart; at.isBefore(sEnd); at = at.plus(Duration.ofMinutes(30)), k++) {
                double rr = RR[i] + ((k % 2 == 0) ? 0.3 : -0.3);
                out.add(new RespiratoryRateRecord.Builder(meta(), at, rr).build());
                double spo2 = k == 4 ? SPO2_MIN[i] : SPO2_AVG[i] + ((k % 3 == 0) ? 1 : 0);
                out.add(new OxygenSaturationRecord.Builder(meta(), at, Percentage.fromValue(Math.min(100.0, spo2))).build());
            }
        }

        // Heart rate samples every 5 minutes from 00:00 to 06:00.
        Instant hrStart = midnight.toInstant();
        Instant hrEnd = midnight.plusHours(6).toInstant();
        if (!hrEnd.isAfter(now)) {
            List<HeartRateRecord.HeartRateSample> samples = new ArrayList<>();
            int k = 0;
            for (Instant at = hrStart; at.isBefore(hrEnd); at = at.plus(Duration.ofMinutes(5)), k++) {
                samples.add(new HeartRateRecord.HeartRateSample(RHR[i] + 2 + (k % 3), at));
            }
            out.add(new HeartRateRecord.Builder(meta(), hrStart, hrEnd, samples).build());
        }

        // Weight at 07:15 and blood pressure at 07:30 (sitting, left upper arm).
        Instant weightAt = midnight.plusHours(7).plusMinutes(15).toInstant();
        if (!weightAt.isAfter(now)) {
            out.add(new WeightRecord.Builder(meta(), weightAt, Mass.fromGrams(WEIGHT_KG[i] * 1000.0)).build());
        }
        Instant bpAt = midnight.plusHours(7).plusMinutes(30).toInstant();
        if (!bpAt.isAfter(now)) {
            out.add(new BloodPressureRecord.Builder(meta(), bpAt,
                    BloodPressureRecord.BloodPressureMeasurementLocation.BLOOD_PRESSURE_MEASUREMENT_LOCATION_LEFT_UPPER_ARM,
                    Pressure.fromMillimetersOfMercury(BP_SYS[i]), Pressure.fromMillimetersOfMercury(BP_DIA[i]),
                    BloodPressureRecord.BodyPosition.BODY_POSITION_SITTING_DOWN).build());
        }

        // VO2 max at 09:00 on days that have a value.
        Instant voAt = midnight.plusHours(9).toInstant();
        if (VO2[i] != null && !voAt.isAfter(now)) {
            out.add(new Vo2MaxRecord.Builder(meta(), voAt,
                    Vo2MaxRecord.Vo2MaxMeasurementMethod.MEASUREMENT_METHOD_OTHER, VO2[i]).build());
        }
    }

    /** Deletes this app's own records for the 10 types. Health Connect never deletes other apps' data here. */
    public static String remove(Context ctx) {
        HealthConnectManager hc = ctx.getApplicationContext().getSystemService(HealthConnectManager.class);
        if (hc == null) return "Health Connect is not available";
        try {
            Instant now = Instant.now();
            Instant start = ZonedDateTime.of(LocalDate.now().minusDays(10), LocalTime.MIDNIGHT, ZoneId.systemDefault()).toInstant();
            TimeInstantRangeFilter range = new TimeInstantRangeFilter.Builder().setStartTime(start).setEndTime(now).build();
            for (Class<? extends Record> type : TYPES) {
                HcAwait.<Void>await((ex, cb) -> hc.deleteRecords(type, range, ex, cb), TIMEOUT_S);
            }
            return "Removed demo readings";
        } catch (RuntimeException e) {
            Log.w(Config.TAG, "demo remove failed: " + e.getClass().getSimpleName());
            return String.valueOf(e.getMessage());
        }
    }
}
