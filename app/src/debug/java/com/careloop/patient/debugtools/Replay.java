package com.careloop.patient.debugtools;

import android.content.Context;
import android.health.connect.HealthConnectManager;
import android.health.connect.InsertRecordsResponse;
import android.health.connect.datatypes.BloodGlucoseRecord;
import android.health.connect.datatypes.BloodPressureRecord;
import android.health.connect.datatypes.HeartRateRecord;
import android.health.connect.datatypes.MealType;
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
import com.careloop.patient.core.plan.CarePlan;
import com.careloop.patient.core.reading.Buckets;
import com.careloop.patient.core.reading.ClientIds;
import com.careloop.patient.core.reading.Metric;
import com.careloop.patient.core.reading.Reading;
import com.careloop.patient.core.reading.SleepStages;
import com.careloop.patient.core.reading.Units;
import com.careloop.patient.data.LocalStore;
import com.careloop.patient.health.HcAwait;
import com.careloop.patient.model.ModelScorer;
import com.careloop.patient.safety.Safety;
import com.careloop.patient.sync.SyncEngine;
import com.careloop.patient.sync.WorkScheduler;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Debug builds only. Replays the synthetic week from tools/make_replay.py (assets/replay/week.csv): day 7 of
 * the file is today, earlier days line up by clock time, and rows after now are left out.
 *
 * By default the readings go straight into this app (its store and outbox), as if Health Connect had sent
 * them, so the phone's Health Connect is never touched. With {@code toHealthConnect} they are written to Health
 * Connect as this app's records instead, which exercises the full read path but is visible to other apps
 * until "Remove demo readings"; that mode is meant for the emulator. Blocking.
 */
public final class Replay {
    private Replay() {}

    /** The data origin on siloed readings, so the server and the screens can tell them apart. */
    public static final String SOURCE = "com.careloop.replay";
    private static final String ASSET = "replay/week.csv";
    private static final int FILE_DAYS = 8;
    private static final long TIMEOUT_S = 60L;

    public static boolean isAvailable() { return true; }

    private static final class Row {
        final String kind;
        final int t;
        final int duration;
        final double value;
        final double value2;
        final String tag;
        Row(String[] f) {
            kind = f[0];
            t = Integer.parseInt(f[1]);
            duration = Integer.parseInt(f[2]);
            value = Double.parseDouble(f[3]);
            value2 = f[4].isEmpty() ? 0 : Double.parseDouble(f[4]);
            tag = f.length > 5 ? f[5] : "";
        }
    }

    public static String run(Context ctx, boolean toHealthConnect) {
        Context app = ctx.getApplicationContext();
        LocalStore store = LocalStore.get(app);
        CarePlan plan = store.carePlan();
        if (plan == null) return "Enroll first";
        List<Row> rows;
        try {
            rows = read(app);
        } catch (IOException | RuntimeException e) {
            return "Replay file not readable: " + e.getClass().getSimpleName();
        }
        ZoneId zone = ZoneId.systemDefault();
        Instant now = Instant.now();
        ZonedDateTime day0 = LocalDate.now(zone).minusDays(FILE_DAYS - 1).atStartOfDay(zone);
        Instant from = plan.monitoring.startDate.atStartOfDay(zone).toInstant();   // the API rejects readings outside the window
        Set<String> metrics = plan.metrics();
        return toHealthConnect ? toHealthConnect(app, rows, day0, from, now, metrics)
                : siloed(app, store, plan, rows, day0, from, now, metrics);
    }

    private static List<Row> read(Context app) throws IOException {
        List<Row> out = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(app.getAssets().open(ASSET), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                if (line.isEmpty() || line.startsWith("#") || line.startsWith("kind,")) continue;
                out.add(new Row(line.split(",", -1)));
            }
        }
        return out;
    }

    private static Instant at(ZonedDateTime day0, int minutes) { return day0.plusMinutes(minutes).toInstant(); }

    /** Nights still in progress are left out whole: a watch writes the session only after waking. */
    private static java.util.Set<String> finishedNights(List<Row> rows, ZonedDateTime day0, Instant now) {
        Map<String, Integer> end = new LinkedHashMap<>();
        for (Row r : rows) if ("sleep".equals(r.kind)) end.merge(r.tag, r.t + r.duration, Math::max);
        java.util.Set<String> out = new java.util.HashSet<>();
        for (Map.Entry<String, Integer> e : end.entrySet()) if (!at(day0, e.getValue()).isAfter(now)) out.add(e.getKey());
        return out;
    }

    private static String meal(String tag) { return tag.isEmpty() ? null : tag; }

    // ---- into the app, Health Connect untouched

    private static String siloed(Context app, LocalStore store, CarePlan plan, List<Row> rows, ZonedDateTime day0,
                                 Instant from, Instant now, Set<String> metrics) {
        List<Reading> out = new ArrayList<>();
        List<Buckets.HrSample> hr = new ArrayList<>();
        Map<String, List<Row>> nights = new LinkedHashMap<>();
        java.util.Set<String> finished = finishedNights(rows, day0, now);
        for (Row r : rows) {
            Instant t = at(day0, r.t);
            Instant end = at(day0, r.t + r.duration);
            if (t.isBefore(from) || end.isAfter(now)) continue;
            String key = "replay:" + r.t;
            switch (r.kind) {
                case "glucose":
                    out.add(Reading.point(ClientIds.forDevice(Metric.BLOOD_GLUCOSE, key), Metric.BLOOD_GLUCOSE, t, r.value,
                            meal(r.tag), SOURCE, Reading.ENTRY_DEVICE));
                    break;
                case "hr": hr.add(new Buckets.HrSample(t, (long) r.value, SOURCE)); break;
                case "steps": {
                    Reading s = Buckets.steps(t, end, (long) r.value, SOURCE, now);
                    if (s != null) out.add(s);
                    break;
                }
                case "sleep":
                    if (finished.contains(r.tag)) nights.computeIfAbsent(r.tag, k -> new ArrayList<>()).add(r);
                    break;
                case "bp":
                    out.add(Reading.bloodPressure(ClientIds.forDevice(Metric.BLOOD_PRESSURE, key), t, (int) r.value,
                            (int) r.value2, SOURCE, Reading.ENTRY_DEVICE));
                    break;
                case "weight":
                    out.add(Reading.point(ClientIds.forDevice(Metric.WEIGHT, key), Metric.WEIGHT, t, r.value, null, SOURCE,
                            Reading.ENTRY_DEVICE));
                    break;
                default: break;
            }
        }
        out.addAll(Buckets.heartRate(hr, now));
        for (List<Row> segs : nights.values()) {
            int start = Integer.MAX_VALUE, end = 0;
            List<SleepStages.Segment> s = new ArrayList<>();
            for (Row r : segs) {
                start = Math.min(start, r.t);
                end = Math.max(end, r.t + r.duration);
                s.add(new SleepStages.Segment(at(day0, r.t).getEpochSecond(), at(day0, r.t + r.duration).getEpochSecond(),
                        stage((int) r.value)));
            }
            Instant a = at(day0, start), b = at(day0, end);
            out.add(Reading.sleepSession(ClientIds.forDevice(Metric.SLEEP_SESSION, "replay:" + start), a, b,
                    SleepStages.compute(a.getEpochSecond(), b.getEpochSecond(), s), SOURCE));
        }
        List<Reading> wanted = new ArrayList<>();
        for (Reading r : out) if (metrics.contains(r.metric)) wanted.add(r);
        List<String> ids = new ArrayList<>();
        for (Reading r : wanted) ids.add(r.clientId);
        Set<String> known = store.knownReadingIds(ids);
        List<Reading> fresh = new ArrayList<>();
        for (Reading r : wanted) if (!known.contains(r.clientId)) fresh.add(r);
        SyncEngine.queueReadings(store, fresh);
        Safety.checkDeviceReadings(app, plan, fresh, now);
        ModelScorer.score(app, plan, store, now);
        WorkScheduler.syncNow(app, WorkScheduler.REASON_MANUAL, false, false);
        Log.i(Config.TAG, "replay: " + fresh.size() + " readings into the app");
        long days = Math.max(1, Duration.between(from.isAfter(day0.toInstant()) ? from : day0.toInstant(), now).toDays() + 1);
        return "Replayed " + fresh.size() + " readings (" + days + " days) into the app. Health Connect was not touched.";
    }

    private static int stage(int hcStage) {
        switch (hcStage) {
            case SleepSessionRecord.StageType.STAGE_TYPE_SLEEPING_DEEP: return SleepStages.DEEP;
            case SleepSessionRecord.StageType.STAGE_TYPE_SLEEPING_REM: return SleepStages.REM;
            case SleepSessionRecord.StageType.STAGE_TYPE_AWAKE: return SleepStages.AWAKE;
            default: return SleepStages.LIGHT;
        }
    }

    // ---- into Health Connect, as this app's records

    private static Metadata meta() {
        return new Metadata.Builder().setRecordingMethod(Metadata.RECORDING_METHOD_AUTOMATICALLY_RECORDED).build();
    }

    private static String toHealthConnect(Context app, List<Row> rows, ZonedDateTime day0, Instant from, Instant now,
                                          Set<String> metrics) {
        HealthConnectManager hc = app.getSystemService(HealthConnectManager.class);
        if (hc == null) return "Health Connect is not available";
        String removed = DemoSeeder.remove(app);
        if (!"Removed demo readings".equals(removed)) return removed;
        List<Record> out = new ArrayList<>();
        Map<Integer, List<HeartRateRecord.HeartRateSample>> hrSlots = new LinkedHashMap<>();
        Map<String, List<Row>> nights = new LinkedHashMap<>();
        java.util.Set<String> finished = finishedNights(rows, day0, now);
        for (Row r : rows) {
            Instant t = at(day0, r.t);
            Instant end = at(day0, r.t + r.duration);
            if (end.isAfter(now)) continue;
            switch (r.kind) {
                case "glucose": {
                    int rel = "after_meal".equals(r.tag) ? BloodGlucoseRecord.RelationToMealType.RELATION_TO_MEAL_AFTER_MEAL
                            : "before_meal".equals(r.tag) ? BloodGlucoseRecord.RelationToMealType.RELATION_TO_MEAL_BEFORE_MEAL
                            : BloodGlucoseRecord.RelationToMealType.RELATION_TO_MEAL_UNKNOWN;
                    out.add(new BloodGlucoseRecord.Builder(meta(), t, BloodGlucoseRecord.SpecimenSource.SPECIMEN_SOURCE_INTERSTITIAL_FLUID,
                            BloodGlucose.fromMillimolesPerLiter(r.value / Units.MG_DL_PER_MMOL_L), rel, MealType.MEAL_TYPE_UNKNOWN).build());
                    break;
                }
                case "hr":
                    hrSlots.computeIfAbsent(r.t - r.t % 15, k -> new ArrayList<>())
                            .add(new HeartRateRecord.HeartRateSample((long) r.value, t));
                    break;
                case "steps": out.add(new StepsRecord.Builder(meta(), t, end, (long) r.value).build()); break;
                case "sleep":
                    if (finished.contains(r.tag)) nights.computeIfAbsent(r.tag, k -> new ArrayList<>()).add(r);
                    break;
                case "bp":
                    out.add(new BloodPressureRecord.Builder(meta(), t,
                            BloodPressureRecord.BloodPressureMeasurementLocation.BLOOD_PRESSURE_MEASUREMENT_LOCATION_LEFT_UPPER_ARM,
                            Pressure.fromMillimetersOfMercury(r.value), Pressure.fromMillimetersOfMercury(r.value2),
                            BloodPressureRecord.BodyPosition.BODY_POSITION_SITTING_DOWN).build());
                    break;
                case "weight": out.add(new WeightRecord.Builder(meta(), t, Mass.fromGrams(r.value * 1000)).build()); break;
                default: break;
            }
        }
        for (Map.Entry<Integer, List<HeartRateRecord.HeartRateSample>> e : hrSlots.entrySet()) {
            Instant a = at(day0, e.getKey());
            Instant b = at(day0, e.getKey() + 15);
            out.add(new HeartRateRecord.Builder(meta(), a, b.isAfter(now) ? now : b, e.getValue()).build());
        }
        for (List<Row> segs : nights.values()) {
            int start = Integer.MAX_VALUE, end = 0;
            List<SleepSessionRecord.Stage> stages = new ArrayList<>();
            for (Row r : segs) {
                start = Math.min(start, r.t);
                end = Math.max(end, r.t + r.duration);
                stages.add(new SleepSessionRecord.Stage(at(day0, r.t), at(day0, r.t + r.duration), (int) r.value));
            }
            out.add(new SleepSessionRecord.Builder(meta(), at(day0, start), at(day0, end)).setStages(stages).build());
        }
        try {
            for (int i = 0; i < out.size(); i += 1000) {
                List<Record> batch = new ArrayList<>(out.subList(i, Math.min(out.size(), i + 1000)));
                HcAwait.<InsertRecordsResponse>await((ex, cb) -> hc.insertRecords(batch, ex, cb), TIMEOUT_S);
            }
        } catch (RuntimeException e) {
            return "Writing to Health Connect failed: " + e.getClass().getSimpleName();
        }
        WorkScheduler.syncNow(app, WorkScheduler.REASON_MANUAL, false, false);
        Log.i(Config.TAG, "replay: " + out.size() + " records to Health Connect");
        return "Wrote " + out.size() + " records to Health Connect. The sync reads the last 2 days of them. "
                + "Remove them with Remove demo readings.";
    }
}
