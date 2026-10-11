package com.careloop.patient.core.api;

import com.careloop.patient.core.json.Js;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** One lab result from GET /v1/me/labs (endpoint 11). The app shows it as given and adds no interpretation. */
public final class LabResult {
    public final String id;
    public final String testName;
    public final Double value;          // may be null for a text-only result
    public final String unit;
    public final String referenceRange;
    public final String flag;           // as set by the care team: "high", "low", "normal", or null
    public final LocalDate collectedOn;
    public final String note;
    public final boolean hasFile;

    public LabResult(String id, String testName, Double value, String unit, String referenceRange, String flag,
                     LocalDate collectedOn, String note, boolean hasFile) {
        this.id = id;
        this.testName = testName == null ? "" : testName;
        this.value = value;
        this.unit = unit;
        this.referenceRange = referenceRange;
        this.flag = flag;
        this.collectedOn = collectedOn;
        this.note = note;
        this.hasFile = hasFile;
    }

    public static LabResult parse(JSONObject o) {
        return new LabResult(Js.str(o, "id"), Js.str(o, "test_name"), Js.num(o, "value"), Js.str(o, "unit"),
                Js.str(o, "reference_range"), Js.str(o, "flag"), Js.date(o, "collected_on"), Js.str(o, "note"),
                Js.bool(o, "has_file", false));
    }

    public static List<LabResult> parseList(JSONObject o) {
        List<LabResult> out = new ArrayList<>();
        JSONArray a = Js.arr(o, "labs");
        for (int i = 0; i < a.length(); i++) out.add(parse(a.optJSONObject(i)));
        return Collections.unmodifiableList(out);
    }
}
