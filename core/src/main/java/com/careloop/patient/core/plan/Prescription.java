package com.careloop.patient.core.plan;

import com.careloop.patient.core.json.Js;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** The current prescription. Each change on the server is a new version. */
public final class Prescription {
    public final int version;
    public final Instant updatedAt;
    public final String prescribedBy;
    public final List<Medicine> medicines;

    public Prescription(int version, Instant updatedAt, String prescribedBy, List<Medicine> medicines) {
        this.version = version;
        this.updatedAt = updatedAt;
        this.prescribedBy = prescribedBy;
        this.medicines = Collections.unmodifiableList(new ArrayList<>(medicines == null
                ? Collections.<Medicine>emptyList() : medicines));
    }

    public static Prescription parse(JSONObject o) {
        if (o == null) return new Prescription(0, null, null, null);
        List<Medicine> meds = new ArrayList<>();
        JSONArray a = Js.arr(o, "medicines");
        for (int i = 0; i < a.length(); i++) meds.add(Medicine.parse(a.optJSONObject(i)));
        return new Prescription(Js.integer(o, "version", 0), Js.instant(o, "updated_at"), Js.str(o, "prescribed_by"), meds);
    }

    public Medicine medicine(String medicineId) {
        for (Medicine m : medicines) if (m.medicineId.equals(medicineId)) return m;
        return null;
    }
}
