package com.careloop.patient.core.reading;

import com.careloop.patient.core.json.Js;

import org.json.JSONException;
import org.json.JSONObject;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * One item for POST /v1/me/readings (endpoint 5), in one of the contract's shapes: a single value,
 * a blood pressure pair, a 15-minute bucket (heart rate, steps), or a sleep session. Keys that the
 * contract leaves out when absent are left out here too.
 */
public final class Reading {
    public static final String ENTRY_DEVICE = "device";
    public static final String ENTRY_MANUAL = "manual";
    public static final int MAX_PER_CALL = 500;

    public final String clientId;
    public final String metric;
    public final Instant time;     // the reading time, or the end of a bucket or session
    private final JSONObject body;

    private Reading(String clientId, String metric, Instant time, JSONObject body) {
        this.clientId = clientId;
        this.metric = metric;
        this.time = time;
        this.body = body;
    }

    public JSONObject toJson() {
        try {
            return new JSONObject(body.toString());
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    public static Reading fromJson(JSONObject o) {
        String metric = Js.str(o, "metric");
        Instant t = Js.instant(o, "time");
        if (t == null) t = Js.instant(o, "end");
        return new Reading(Js.str(o, "client_id"), metric, t, o);
    }

    private static JSONObject base(String clientId, String metric) throws JSONException {
        if (!Metric.isKnown(metric)) throw new IllegalArgumentException("unknown metric " + metric);
        JSONObject o = new JSONObject();
        o.put("client_id", clientId);
        o.put("metric", metric);
        return o;
    }

    private static Object number(double v) {
        return v == Math.rint(v) && Math.abs(v) < 1e15 ? (Object) (long) v : (Object) v;
    }

    /** A single value: glucose, weight, oxygen, resting heart rate, or breathing rate. */
    public static Reading point(String clientId, String metric, Instant time, double value, String meal, String source,
                                String entry) {
        try {
            JSONObject o = base(clientId, metric);
            o.put("time", Js.iso(time));
            o.put("value", number(value));
            o.put("unit", Metric.unit(metric));
            Js.putIfPresent(o, "meal", meal);
            Js.putIfPresent(o, "source", source);
            Js.putIfPresent(o, "entry", entry);
            return new Reading(clientId, metric, time, o);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    public static Reading bloodPressure(String clientId, Instant time, int systolic, int diastolic, String source,
                                        String entry) {
        try {
            JSONObject o = base(clientId, Metric.BLOOD_PRESSURE);
            o.put("time", Js.iso(time));
            o.put("systolic", systolic);
            o.put("diastolic", diastolic);
            o.put("unit", "mmHg");
            Js.putIfPresent(o, "source", source);
            Js.putIfPresent(o, "entry", entry);
            return new Reading(clientId, Metric.BLOOD_PRESSURE, time, o);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    public static Reading heartRateBucket(String clientId, Instant start, Instant end, double avg, long min, long max,
                                          long count, String source) {
        try {
            JSONObject o = base(clientId, Metric.HEART_RATE);
            o.put("start", Js.iso(start));
            o.put("end", Js.iso(end));
            o.put("avg", number(Math.round(avg * 10.0) / 10.0));
            o.put("min", min);
            o.put("max", max);
            o.put("count", count);
            o.put("unit", "bpm");
            Js.putIfPresent(o, "source", source);
            return new Reading(clientId, Metric.HEART_RATE, end, o);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    public static Reading stepsBucket(String clientId, Instant start, Instant end, long steps, String source) {
        try {
            JSONObject o = base(clientId, Metric.STEPS);
            o.put("start", Js.iso(start));
            o.put("end", Js.iso(end));
            o.put("value", steps);
            o.put("unit", "count");
            Js.putIfPresent(o, "source", source);
            return new Reading(clientId, Metric.STEPS, end, o);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    public static Reading sleepSession(String clientId, Instant start, Instant end, SleepStages stages, String source) {
        try {
            JSONObject o = base(clientId, Metric.SLEEP_SESSION);
            o.put("start", Js.iso(start));
            o.put("end", Js.iso(end));
            JSONObject s = new JSONObject();
            s.put("deep", stages.deepMin);
            s.put("light", stages.lightMin);
            s.put("rem", stages.remMin);
            s.put("awake", stages.awakeMin);
            o.put("stages_min", s);
            if (stages.wakeCount != null) o.put("wake_count", stages.wakeCount.intValue());
            Js.putIfPresent(o, "source", source);
            return new Reading(clientId, Metric.SLEEP_SESSION, end, o);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The reading as safety-rule facts, for example glucose_mg_dl or systolic_mmhg. */
    public Map<String, Object> facts() {
        Map<String, Object> f = new LinkedHashMap<>();
        Double v = Js.num(body, "value");
        switch (metric) {
            case Metric.BLOOD_GLUCOSE: if (v != null) f.put("glucose_mg_dl", v); break;
            case Metric.WEIGHT: if (v != null) f.put("weight_kg", v); break;
            case Metric.OXYGEN_SATURATION: if (v != null) f.put("spo2_pct", v); break;
            case Metric.RESTING_HEART_RATE: if (v != null) f.put("resting_heart_rate_bpm", v); break;
            case Metric.RESPIRATORY_RATE: if (v != null) f.put("respiratory_rate", v); break;
            case Metric.BLOOD_PRESSURE:
                f.put("systolic_mmhg", Js.num(body, "systolic"));
                f.put("diastolic_mmhg", Js.num(body, "diastolic"));
                f.put("systolic_bp", Js.num(body, "systolic"));     // the Backend's packs use these names
                f.put("diastolic_bp", Js.num(body, "diastolic"));
                break;
            case Metric.HEART_RATE:
                f.put("heart_rate_bpm", Js.num(body, "avg"));
                f.put("heart_rate_max_bpm", Js.num(body, "max"));
                break;
            case Metric.STEPS: if (v != null) f.put("steps_15m", v); break;
            default: break;
        }
        f.values().removeIf(x -> x == null);
        return Collections.unmodifiableMap(f);
    }

    /** The main number, for the model features and the screen. Null for a sleep session. */
    public Double value() {
        if (Metric.HEART_RATE.equals(metric)) return Js.num(body, "avg");
        if (Metric.BLOOD_PRESSURE.equals(metric)) return Js.num(body, "systolic");
        return Js.num(body, "value");
    }

    public Double diastolic() { return Js.num(body, "diastolic"); }

    public String meal() { return Js.str(body, "meal"); }

    public String entry() { return Js.str(body, "entry"); }

    public Instant start() { return Js.instant(body, "start"); }

    /** Minutes in one sleep stage ("deep", "light", "rem", "awake"), or null when this is not a sleep session. */
    public Integer stageMinutes(String stage) {
        JSONObject s = Js.obj(body, "stages_min");
        Double v = s == null ? null : Js.num(s, stage);
        return v == null ? null : v.intValue();
    }

    /** Wake-ups in a sleep session, or null when unknown. */
    public Integer wakeCount() {
        Double v = Js.num(body, "wake_count");
        return v == null ? null : v.intValue();
    }

    /** The highest value in a heart-rate bucket, or null. */
    public Double max() { return Js.num(body, "max"); }

    public Long count() {
        Double c = Js.num(body, "count");
        return c == null ? null : c.longValue();
    }
}
