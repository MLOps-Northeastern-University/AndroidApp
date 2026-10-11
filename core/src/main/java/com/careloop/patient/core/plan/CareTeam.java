package com.careloop.patient.core.plan;

import com.careloop.patient.core.json.Js;

import org.json.JSONObject;

public final class CareTeam {
    public final String doctor;
    public final String hospital;
    public final String clinicPhone;
    public final String hours;

    public CareTeam(String doctor, String hospital, String clinicPhone, String hours) {
        this.doctor = doctor == null ? "" : doctor;
        this.hospital = hospital == null ? "" : hospital;
        this.clinicPhone = clinicPhone;
        this.hours = hours;
    }

    public static CareTeam parse(JSONObject o) {
        return new CareTeam(Js.str(o, "doctor"), Js.str(o, "hospital"), Js.str(o, "clinic_phone"), Js.str(o, "hours"));
    }

    /** The clinic phone as digits only, for the dialer. Null when there is none. */
    public String dialNumber() {
        if (clinicPhone == null) return null;
        String d = clinicPhone.replaceAll("[^0-9+]", "");
        return d.isEmpty() ? null : d;
    }
}
