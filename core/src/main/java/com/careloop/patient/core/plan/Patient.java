package com.careloop.patient.core.plan;

import com.careloop.patient.core.json.Js;

import org.json.JSONObject;

/** The patient profile from the care plan. Only preferred name, phone, and email can change on the phone. */
public final class Patient {
    public final String firstName;
    public final String preferredName;   // may be null
    public final String phone;           // may be null
    public final String email;           // may be null

    public Patient(String firstName, String preferredName, String phone, String email) {
        this.firstName = firstName == null ? "" : firstName;
        this.preferredName = preferredName;
        this.phone = phone;
        this.email = email;
    }

    /** What the app calls the patient: the preferred name when set, else the first name. */
    public String displayName() {
        return preferredName != null && !preferredName.trim().isEmpty() ? preferredName.trim() : firstName;
    }

    public static Patient parse(JSONObject o) {
        if (o == null) return new Patient("", null, null, null);
        return new Patient(Js.str(o, "first_name"), Js.str(o, "preferred_name"), Js.str(o, "phone"), Js.str(o, "email"));
    }
}
