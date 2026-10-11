package com.careloop.patient.data;

import com.careloop.patient.core.Baseline;
import com.careloop.patient.core.Medication;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** The care plan from enrollment. Stored only as encrypted JSON (it includes the API token). */
public final class CarePlan {
    public final String enrollmentId;
    public final String token;
    public final String patientFirstName;
    public final String careTeamName;
    public final String doctorShortName;
    public final String hospitalName;
    public final String nurseLinePhone;
    public final String nurseLineHours;
    public final boolean hasIncision;
    public final LocalDate dischargeDate;
    public final int windowDays;
    public final int stepGoal;
    public final Baseline baseline;
    public final List<Medication> medications;
    public final String procedureGroup;
    public final boolean monitorWeight;
    public final boolean monitorBp;
    public final Double baselineWeightKg;
    public final List<String> checkInQuestions;   // null = use the per-procedure defaults
    public final List<Appointment> appointments;
    public final List<GuideSection> guide;

    public CarePlan(String enrollmentId, String token, String patientFirstName, String careTeamName,
                    String doctorShortName, String hospitalName, String nurseLinePhone, String nurseLineHours,
                    boolean hasIncision, LocalDate dischargeDate, int windowDays, int stepGoal,
                    Baseline baseline, List<Medication> medications,
                    String procedureGroup, boolean monitorWeight, boolean monitorBp, Double baselineWeightKg,
                    List<String> checkInQuestions, List<Appointment> appointments, List<GuideSection> guide) {
        this.enrollmentId = enrollmentId;
        this.token = token;
        this.patientFirstName = patientFirstName;
        this.careTeamName = careTeamName;
        this.doctorShortName = doctorShortName;
        this.hospitalName = hospitalName;
        this.nurseLinePhone = nurseLinePhone;
        this.nurseLineHours = nurseLineHours;
        this.hasIncision = hasIncision;
        this.dischargeDate = dischargeDate;
        this.windowDays = windowDays;
        this.stepGoal = stepGoal;
        this.baseline = baseline;
        this.medications = Collections.unmodifiableList(
                medications == null ? new ArrayList<Medication>() : new ArrayList<>(medications));
        this.procedureGroup = procedureGroup == null || procedureGroup.isEmpty() ? "other" : procedureGroup;
        this.monitorWeight = monitorWeight;
        this.monitorBp = monitorBp;
        this.baselineWeightKg = baselineWeightKg;
        this.checkInQuestions = checkInQuestions == null ? null : Collections.unmodifiableList(new ArrayList<>(checkInQuestions));
        this.appointments = Collections.unmodifiableList(
                appointments == null ? new ArrayList<Appointment>() : new ArrayList<>(appointments));
        this.guide = Collections.unmodifiableList(guide == null ? new ArrayList<GuideSection>() : new ArrayList<>(guide));
    }

    /** Reads the POST /v1/enroll response shape. */
    public static CarePlan fromEnrollJson(JSONObject enrollResponse) throws JSONException {
        JSONObject plan = enrollResponse.getJSONObject("carePlan");
        return fromPlan(plan, enrollResponse.getString("enrollmentId"), enrollResponse.getString("token"));
    }

    /** Storage form: the flattened care plan plus enrollmentId and token. */
    public static CarePlan fromJson(JSONObject o) throws JSONException {
        return fromPlan(o, o.getString("enrollmentId"), o.getString("token"));
    }

    private static CarePlan fromPlan(JSONObject p, String enrollmentId, String token) throws JSONException {
        int stepGoal = p.getInt("stepGoal");
        JSONObject b = p.getJSONObject("baseline");
        Baseline baseline = new Baseline(b.getInt("restingHr"), b.getInt("restingHrBand"),
                b.getDouble("respRate"), b.getDouble("respRateBand"), b.getDouble("spo2"), stepGoal);
        List<Medication> meds = new ArrayList<>();
        JSONArray arr = p.optJSONArray("medications");
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) {
                JSONObject m = arr.getJSONObject(i);
                List<String> schedule = new ArrayList<>();
                JSONArray s = m.optJSONArray("schedule");
                if (s != null) for (int j = 0; j < s.length(); j++) schedule.add(s.getString(j));
                String end = m.isNull("endDate") ? null : m.optString("endDate", null);
                meds.add(new Medication(m.getString("name"), m.optString("dose", ""), schedule, end));
            }
        }
        Double baselineWeightKg = b.isNull("weightKg") ? null : b.optDouble("weightKg");
        if (baselineWeightKg != null && baselineWeightKg.isNaN()) baselineWeightKg = null;
        List<String> questions = null;
        JSONArray qa = p.isNull("checkInQuestions") ? null : p.optJSONArray("checkInQuestions");
        if (qa != null) {
            questions = new ArrayList<>();
            for (int i = 0; i < qa.length(); i++) questions.add(qa.getString(i));
        }
        List<Appointment> appts = new ArrayList<>();
        JSONArray aa = p.optJSONArray("appointments");
        if (aa != null) {
            for (int i = 0; i < aa.length(); i++) {
                JSONObject a = aa.getJSONObject(i);
                appts.add(new Appointment(a.getString("title"), a.optString("clinician", ""),
                        a.optString("location", ""), ZonedDateTime.parse(a.getString("start")),
                        a.isNull("notes") ? "" : a.optString("notes", "")));
            }
        }
        List<GuideSection> guide = new ArrayList<>();
        JSONArray ga = p.optJSONArray("guide");
        if (ga != null) {
            for (int i = 0; i < ga.length(); i++) {
                JSONObject g = ga.getJSONObject(i);
                List<String> items = new ArrayList<>();
                JSONArray it = g.optJSONArray("items");
                if (it != null) for (int j = 0; j < it.length(); j++) items.add(it.getString(j));
                guide.add(new GuideSection(g.getString("title"), g.optString("style", GuideSection.STYLE_NORMAL), items));
            }
        }
        return new CarePlan(enrollmentId, token,
                p.getString("patientFirstName"),
                p.getString("careTeamName"),
                p.getString("doctorShortName"),
                p.getString("hospitalName"),
                p.getString("nurseLinePhone"),
                p.getString("nurseLineHours"),
                p.optBoolean("hasIncision", false),
                LocalDate.parse(p.getString("dischargeDate")),
                p.getInt("windowDays"),
                stepGoal,
                baseline,
                meds,
                p.isNull("procedureGroup") ? "other" : p.optString("procedureGroup", "other"),
                p.optBoolean("monitorWeight", false),
                p.optBoolean("monitorBp", false),
                baselineWeightKg,
                questions,
                appts,
                guide);
    }

    public JSONObject toJson() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("enrollmentId", enrollmentId);
        o.put("token", token);
        o.put("patientFirstName", patientFirstName);
        o.put("careTeamName", careTeamName);
        o.put("doctorShortName", doctorShortName);
        o.put("hospitalName", hospitalName);
        o.put("nurseLinePhone", nurseLinePhone);
        o.put("nurseLineHours", nurseLineHours);
        o.put("hasIncision", hasIncision);
        o.put("dischargeDate", dischargeDate.toString());
        o.put("windowDays", windowDays);
        o.put("stepGoal", stepGoal);
        JSONObject b = new JSONObject();
        b.put("restingHr", baseline.restingHr);
        b.put("restingHrBand", baseline.restingHrBand);
        b.put("respRate", baseline.respRate);
        b.put("respRateBand", baseline.respRateBand);
        b.put("spo2", baseline.spo2);
        b.put("weightKg", baselineWeightKg == null ? JSONObject.NULL : baselineWeightKg);
        o.put("baseline", b);
        o.put("procedureGroup", procedureGroup);
        o.put("monitorWeight", monitorWeight);
        o.put("monitorBp", monitorBp);
        if (checkInQuestions == null) {
            o.put("checkInQuestions", JSONObject.NULL);
        } else {
            JSONArray qa = new JSONArray();
            for (String q : checkInQuestions) qa.put(q);
            o.put("checkInQuestions", qa);
        }
        JSONArray aa = new JSONArray();
        for (Appointment a : appointments) {
            JSONObject ao = new JSONObject();
            ao.put("title", a.title);
            ao.put("clinician", a.clinician);
            ao.put("location", a.location);
            ao.put("start", a.start.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME));
            ao.put("notes", a.notes);
            aa.put(ao);
        }
        o.put("appointments", aa);
        JSONArray ga = new JSONArray();
        for (GuideSection g : guide) {
            JSONObject go = new JSONObject();
            go.put("title", g.title);
            go.put("style", g.style);
            JSONArray it = new JSONArray();
            for (String item : g.items) it.put(item);
            go.put("items", it);
            ga.put(go);
        }
        o.put("guide", ga);
        JSONArray meds = new JSONArray();
        for (Medication m : medications) {
            JSONObject mo = new JSONObject();
            mo.put("name", m.name);
            mo.put("dose", m.dose);
            JSONArray s = new JSONArray();
            for (String x : m.schedule) s.put(x);
            mo.put("schedule", s);
            mo.put("endDate", m.endDate == null ? JSONObject.NULL : m.endDate);
            meds.put(mo);
        }
        o.put("medications", meds);
        return o;
    }
}
