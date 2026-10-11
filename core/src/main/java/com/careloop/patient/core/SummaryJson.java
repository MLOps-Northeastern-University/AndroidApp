package com.careloop.patient.core;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.LocalDate;

public final class SummaryJson {
    private SummaryJson() {}

    public static JSONObject toJson(DailySummary s) throws JSONException {
        JSONObject o = new JSONObject();
        o.put("date", s.date.toString());
        if (s.steps != null) o.put("steps", s.steps.longValue());
        if (s.distanceMeters != null) o.put("distanceMeters", s.distanceMeters.doubleValue());
        if (s.restingHr != null) o.put("restingHr", s.restingHr.intValue());
        o.put("restingHrEstimated", s.restingHrEstimated);
        if (s.spo2AvgPct != null) o.put("spo2Avg", s.spo2AvgPct.doubleValue());
        if (s.spo2MinPct != null) o.put("spo2Min", s.spo2MinPct.doubleValue());
        if (s.respRateAvg != null) o.put("respRateAvg", s.respRateAvg.doubleValue());
        if (s.sleepMinutes != null) o.put("sleepMinutes", s.sleepMinutes.intValue());
        if (s.wakeCount != null) o.put("wakeCount", s.wakeCount.intValue());
        if (s.vo2Max != null) o.put("vo2Max", s.vo2Max.doubleValue());
        if (s.weightKg != null) o.put("weightKg", s.weightKg.doubleValue());
        if (s.bpSystolic != null) o.put("bpSystolic", s.bpSystolic.intValue());
        if (s.bpDiastolic != null) o.put("bpDiastolic", s.bpDiastolic.intValue());
        if (s.bpSystolicMax != null) o.put("bpSystolicMax", s.bpSystolicMax.intValue());
        if (s.bpDiastolicMax != null) o.put("bpDiastolicMax", s.bpDiastolicMax.intValue());
        if (s.bpSystolicMin != null) o.put("bpSystolicMin", s.bpSystolicMin.intValue());
        JSONArray src = new JSONArray();
        for (String p : s.sources) src.put(p);
        o.put("sources", src);
        return o;
    }

    public static DailySummary fromJson(JSONObject o) throws JSONException {
        DailySummary.Builder b = new DailySummary.Builder(LocalDate.parse(o.getString("date")));
        if (o.has("steps")) b.steps(o.getLong("steps"));
        if (o.has("distanceMeters")) b.distanceMeters(o.getDouble("distanceMeters"));
        if (o.has("restingHr")) b.restingHr(o.getInt("restingHr"));
        b.restingHrEstimated(o.optBoolean("restingHrEstimated", false));
        if (o.has("spo2Avg")) b.spo2AvgPct(o.getDouble("spo2Avg"));
        if (o.has("spo2Min")) b.spo2MinPct(o.getDouble("spo2Min"));
        if (o.has("respRateAvg")) b.respRateAvg(o.getDouble("respRateAvg"));
        if (o.has("sleepMinutes")) b.sleepMinutes(o.getInt("sleepMinutes"));
        if (o.has("wakeCount")) b.wakeCount(o.getInt("wakeCount"));
        if (o.has("vo2Max")) b.vo2Max(o.getDouble("vo2Max"));
        if (o.has("weightKg")) b.weightKg(o.getDouble("weightKg"));
        if (o.has("bpSystolic")) b.bpSystolic(o.getInt("bpSystolic"));
        if (o.has("bpDiastolic")) b.bpDiastolic(o.getInt("bpDiastolic"));
        if (o.has("bpSystolicMax")) b.bpSystolicMax(o.getInt("bpSystolicMax"));
        if (o.has("bpDiastolicMax")) b.bpDiastolicMax(o.getInt("bpDiastolicMax"));
        if (o.has("bpSystolicMin")) b.bpSystolicMin(o.getInt("bpSystolicMin"));
        JSONArray src = o.optJSONArray("sources");
        if (src != null) for (int i = 0; i < src.length(); i++) b.addSource(src.getString(i));
        return b.build();
    }
}
