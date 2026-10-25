package com.careloop.patient.core.plan;

import com.careloop.patient.core.json.Js;
import com.careloop.patient.core.pack.Pack;
import com.careloop.patient.core.pack.Question;
import com.careloop.patient.core.pack.SafetyRule;
import com.careloop.patient.core.reading.Metric;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The care plan as the app keeps it: the contract's shape. The Backend's answer to GET /v1/me/care-plan
 * (endpoint 2) is turned into this shape by {@link BackendPlan} before it is saved.
 */
public final class CarePlan {
    public final int version;
    public final Patient patient;
    public final Monitoring monitoring;
    public final CareTeam careTeam;
    public final List<ConditionRef> conditions;
    public final List<Pack> packs;
    public final Prescription prescription;
    public final List<Appointment> appointments;
    public final PlanSettings settings;

    public CarePlan(int version, Patient patient, Monitoring monitoring, CareTeam careTeam, List<ConditionRef> conditions,
                    List<Pack> packs, Prescription prescription, List<Appointment> appointments, PlanSettings settings) {
        this.version = version;
        this.patient = patient;
        this.monitoring = monitoring;
        this.careTeam = careTeam;
        this.conditions = Collections.unmodifiableList(new ArrayList<>(conditions));
        this.packs = Collections.unmodifiableList(new ArrayList<>(packs));
        this.prescription = prescription;
        this.appointments = Collections.unmodifiableList(new ArrayList<>(appointments));
        this.settings = settings;
    }

    public static CarePlan parse(JSONObject o) throws JSONException {
        if (o == null) throw new JSONException("care plan missing");
        List<ConditionRef> conditions = new ArrayList<>();
        JSONArray ca = Js.arr(o, "conditions");
        for (int i = 0; i < ca.length(); i++) conditions.add(ConditionRef.parse(ca.optJSONObject(i)));
        List<Pack> packs = new ArrayList<>();
        JSONArray pa = Js.arr(o, "packs");
        for (int i = 0; i < pa.length(); i++) packs.add(Pack.parse(pa.optJSONObject(i)));
        List<Appointment> appts = new ArrayList<>();
        JSONArray aa = Js.arr(o, "appointments");
        for (int i = 0; i < aa.length(); i++) appts.add(Appointment.parse(aa.optJSONObject(i)));
        return new CarePlan(Js.integer(o, "version", 0), Patient.parse(Js.obj(o, "patient")),
                Monitoring.parse(Js.obj(o, "monitoring")), CareTeam.parse(Js.obj(o, "care_team")), conditions, packs,
                Prescription.parse(Js.obj(o, "prescription")), appts, PlanSettings.parse(Js.obj(o, "settings")));
    }

    public Pack pack(String id) {
        for (Pack p : packs) if (p.id.equals(id)) return p;
        return null;
    }

    /**
     * The metrics the phone reads for every pack, without duplicates, in pack order, as app metric names
     * ({@link Metric#normalize}). Pack metrics the phone cannot read, such as a model output, are left out.
     */
    public Set<String> metrics() {
        Set<String> out = new LinkedHashSet<>();
        for (Pack p : packs) for (String m : p.metrics) if (Metric.isKnown(m)) out.add(Metric.normalize(m));
        return out;
    }

    /** True when a pack needs the watch's wrist movement ({@link Metric#fromWristMovement}). */
    public boolean wantsWatch() {
        for (Pack p : packs) for (String m : p.metrics) if (Metric.fromWristMovement(m)) return true;
        return false;
    }

    /** The union of every pack's supported questions, without duplicate ids, first pack first. */
    public List<Question> questions() {
        Map<String, Question> out = new LinkedHashMap<>();
        for (Pack p : packs) for (Question q : p.questions) if (q.isSupported() && !out.containsKey(q.id)) out.put(q.id, q);
        return new ArrayList<>(out.values());
    }

    /** Appointments that are not cancelled and have not ended, soonest first. */
    public List<Appointment> upcoming(java.time.Instant now) {
        List<Appointment> out = new ArrayList<>();
        for (Appointment a : appointments) {
            if (a.isCancelled() || a.start == null) continue;
            java.time.Instant end = a.end == null ? a.start : a.end;
            if (end.isAfter(now)) out.add(a);
        }
        out.sort((x, y) -> x.start.compareTo(y.start));
        return out;
    }

    public List<SafetyRule> safetyRules() {
        List<SafetyRule> out = new ArrayList<>();
        for (Pack p : packs) out.addAll(p.safetyRules);
        return out;
    }
}
