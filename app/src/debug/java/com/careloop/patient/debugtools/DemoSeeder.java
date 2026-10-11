package com.careloop.patient.debugtools;

import android.content.Context;
import android.health.connect.HealthConnectManager;
import android.health.connect.InsertRecordsResponse;
import android.health.connect.TimeInstantRangeFilter;
import android.health.connect.datatypes.BloodGlucoseRecord;
import android.health.connect.datatypes.BloodPressureRecord;
import android.health.connect.datatypes.HeartRateRecord;
import android.health.connect.datatypes.Metadata;
import android.health.connect.datatypes.Record;
import android.health.connect.datatypes.SleepSessionRecord;
import android.health.connect.datatypes.StepsRecord;
import android.health.connect.datatypes.WeightRecord;
import android.health.connect.datatypes.units.BloodGlucose;
import android.health.connect.datatypes.units.Mass;
import android.health.connect.datatypes.units.Pressure;
import android.util.Log;

import com.careloop.patient.Config;
import com.careloop.patient.core.reading.Units;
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
 * Debug builds only. Writes two synthetic days and the last two hours into Health Connect as this app's own
 * records, for the demo packs' metrics: steps, heart rate, sleep, blood glucose, blood pressure, and weight.
 * The last hour has a rising blood sugar after a meal, so the demo model has inputs and nudges. Blocking.
 */
public final class DemoSeeder {
    private DemoSeeder() {}

    private static final long TIMEOUT_S = 60L;
    private static final int BATCH = 1000;

    private static final List<Class<? extends Record>> TYPES = Arrays.asList(StepsRecord.class, HeartRateRecord.class,
            SleepSessionRecord.class, BloodGlucoseRecord.class, BloodPressureRecord.class, WeightRecord.class);

    public static boolean isAvailable() { return true; }

    public static String[] writePermissions() {
        return new String[] {
                "android.permission.health.WRITE_STEPS",
                "android.permission.health.WRITE_HEART_RATE",
                "android.permission.health.WRITE_SLEEP",
                "android.permission.health.WRITE_BLOOD_GLUCOSE",
                "android.permission.health.WRITE_BLOOD_PRESSURE",
                "android.permission.health.WRITE_WEIGHT"
        };
    }

    private static Metadata meta() {
        return new Metadata.Builder().setRecordingMethod(Metadata.RECORDING_METHOD_AUTOMATICALLY_RECORDED).build();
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
            for (int i = 2; i >= 0; i--) addDay(records, today.minusDays(i), i, zone, now);
            addLastTwoHours(records, now);
            for (int from = 0; from < records.size(); from += BATCH) {
                final List<Record> batch = new ArrayList<>(records.subList(from, Math.min(records.size(), from + BATCH)));
                HcAwait.<InsertRecordsResponse>await((ex, cb) -> hc.insertRecords(batch, ex, cb), TIMEOUT_S);
            }
            Log.i(Config.TAG, "demo seed inserted records: " + records.size());
            return "Seeded " + records.size() + " readings";
        } catch (RuntimeException e) {
            Log.w(Config.TAG, "demo seed failed: " + e.getClass().getSimpleName());
            return "Seeding failed: " + e.getClass().getSimpleName();
        }
    }

    private static Record glucose(Instant at, double mgDl, int relation) {
        return new BloodGlucoseRecord.Builder(meta(), at, BloodGlucoseRecord.SpecimenSource.SPECIMEN_SOURCE_CAPILLARY_BLOOD,
                BloodGlucose.fromMillimolesPerLiter(mgDl / Units.MG_DL_PER_MMOL_L), relation,
                android.health.connect.datatypes.MealType.MEAL_TYPE_UNKNOWN).build();
    }

    /** One day, up to 2 hours ago; {@code daysAgo} 0 is today. */
    private static void addDay(List<Record> out, LocalDate date, int daysAgo, ZoneId zone, Instant now) {
        ZonedDateTime midnight = ZonedDateTime.of(date, LocalTime.MIDNIGHT, zone);
        Instant cutoff = now.minus(Duration.ofHours(2));

        // Sleep from 23:10 the night before to 06:40, with deep, light, REM, and two short wake-ups.
        Instant s0 = midnight.minusMinutes(50).toInstant();
        Instant s1 = midnight.plusHours(6).plusMinutes(40).toInstant();
        if (!s1.isAfter(cutoff)) {
            int[][] plan = {{20, 4}, {70, 5}, {90, 4}, {25, 6}, {5, 1}, {80, 4}, {30, 6}, {4, 1}, {66, 4}, {60, 6}};
            List<SleepSessionRecord.Stage> stages = new ArrayList<>();
            Instant t = s0;
            for (int[] p : plan) {
                Instant e = t.plus(Duration.ofMinutes(p[0]));
                if (e.isAfter(s1)) e = s1;
                stages.add(new SleepSessionRecord.Stage(t, e, p[1]));
                t = e;
            }
            out.add(new SleepSessionRecord.Builder(meta(), s0, s1).setStages(stages).build());
        }

        // Steps and heart rate in 15-minute blocks from 07:00 to 21:00.
        for (int q = 0; q < 56; q++) {
            Instant a = midnight.plusHours(7).plusMinutes(15L * q).toInstant();
            Instant b = a.plus(Duration.ofMinutes(15));
            if (b.isAfter(cutoff)) break;
            long steps = (q % 8 == 3) ? 900 : 60 + (q * 37L) % 140;
            out.add(new StepsRecord.Builder(meta(), a, b, steps).build());
            List<HeartRateRecord.HeartRateSample> hr = new ArrayList<>();
            for (int k = 0; k < 3; k++) {
                hr.add(new HeartRateRecord.HeartRateSample(steps > 500 ? 104 + k * 3 : 72 + (q + k) % 9, a.plus(Duration.ofMinutes(5L * k))));
            }
            out.add(new HeartRateRecord.Builder(meta(), a, b, hr).build());
        }

        // Blood sugar: fasting, after breakfast, after lunch, after dinner.
        int[][] g = {{7, 0, 118, BloodGlucoseRecord.RelationToMealType.RELATION_TO_MEAL_FASTING},
                {9, 30, 164 + daysAgo * 6, BloodGlucoseRecord.RelationToMealType.RELATION_TO_MEAL_AFTER_MEAL},
                {14, 0, 172, BloodGlucoseRecord.RelationToMealType.RELATION_TO_MEAL_AFTER_MEAL},
                {20, 15, 158, BloodGlucoseRecord.RelationToMealType.RELATION_TO_MEAL_AFTER_MEAL}};
        for (int[] x : g) {
            Instant at = midnight.plusHours(x[0]).plusMinutes(x[1]).toInstant();
            if (!at.isAfter(cutoff)) out.add(glucose(at, x[2], x[3]));
        }

        // Weight at 07:10 and blood pressure at 07:20.
        Instant w = midnight.plusHours(7).plusMinutes(10).toInstant();
        if (!w.isAfter(cutoff)) out.add(new WeightRecord.Builder(meta(), w, Mass.fromGrams((86.4 - daysAgo * 0.2) * 1000)).build());
        Instant bp = midnight.plusHours(7).plusMinutes(20).toInstant();
        if (!bp.isAfter(cutoff)) {
            out.add(new BloodPressureRecord.Builder(meta(), bp,
                    BloodPressureRecord.BloodPressureMeasurementLocation.BLOOD_PRESSURE_MEASUREMENT_LOCATION_LEFT_UPPER_ARM,
                    Pressure.fromMillimetersOfMercury(136 + daysAgo), Pressure.fromMillimetersOfMercury(86),
                    BloodPressureRecord.BodyPosition.BODY_POSITION_SITTING_DOWN).build());
        }
    }

    /** The last two hours: a meal 45 minutes ago, blood sugar rising since, a short walk, and a steady heart rate. */
    private static void addLastTwoHours(List<Record> out, Instant now) {
        Instant start = now.minus(Duration.ofHours(2));
        for (int q = 0; q < 8; q++) {
            Instant a = start.plus(Duration.ofMinutes(15L * q));
            Instant b = a.plus(Duration.ofMinutes(15));
            out.add(new StepsRecord.Builder(meta(), a, b, q < 4 ? 220 : 30).build());
            List<HeartRateRecord.HeartRateSample> hr = new ArrayList<>();
            for (int k = 0; k < 3; k++) hr.add(new HeartRateRecord.HeartRateSample(80 + (q + k) % 4, a.plus(Duration.ofMinutes(5L * k))));
            out.add(new HeartRateRecord.Builder(meta(), a, b.isAfter(now) ? now : b, hr).build());
        }
        int after = BloodGlucoseRecord.RelationToMealType.RELATION_TO_MEAL_AFTER_MEAL;
        out.add(glucose(now.minus(Duration.ofMinutes(45)), 142, after));
        out.add(glucose(now.minus(Duration.ofMinutes(30)), 156, BloodGlucoseRecord.RelationToMealType.RELATION_TO_MEAL_GENERAL));
        out.add(glucose(now.minus(Duration.ofMinutes(15)), 170, BloodGlucoseRecord.RelationToMealType.RELATION_TO_MEAL_GENERAL));
        out.add(glucose(now.minus(Duration.ofMinutes(2)), 184, BloodGlucoseRecord.RelationToMealType.RELATION_TO_MEAL_GENERAL));
    }

    /** Deletes this app's own records for the demo types. Health Connect never deletes other apps' data here. */
    public static String remove(Context ctx) {
        HealthConnectManager hc = ctx.getApplicationContext().getSystemService(HealthConnectManager.class);
        if (hc == null) return "Health Connect is not available";
        try {
            Instant now = Instant.now().plus(Duration.ofMinutes(5));
            Instant start = ZonedDateTime.of(LocalDate.now().minusDays(10), LocalTime.MIDNIGHT, ZoneId.systemDefault()).toInstant();
            TimeInstantRangeFilter range = new TimeInstantRangeFilter.Builder().setStartTime(start).setEndTime(now).build();
            for (Class<? extends Record> type : TYPES) {
                HcAwait.<Void>await((ex, cb) -> hc.deleteRecords(type, range, ex, cb), TIMEOUT_S);
            }
            return "Removed demo readings";
        } catch (RuntimeException e) {
            Log.w(Config.TAG, "demo remove failed: " + e.getClass().getSimpleName());
            return "Removing failed. Allow CareLoop to write to Health Connect, or delete its data in the Health "
                    + "Connect app (App permissions > CareLoop).";
        }
    }
}
