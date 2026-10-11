package com.careloop.patient.core;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class FhirMedicationParser {
    private FhirMedicationParser() {}

    private static final Set<String> SKIP_STATUS = new HashSet<>(Arrays.asList(
            "entered-in-error", "cancelled", "stopped", "not-taken"));

    public static List<Medication> parse(List<String> resourceJsons) {
        List<JSONObject> resources = new ArrayList<>();
        if (resourceJsons != null) {
            for (String s : resourceJsons) {
                if (s == null) continue;
                try { resources.add(new JSONObject(s)); } catch (JSONException ignored) { /* skip bad resource */ }
            }
        }
        Map<String, String> medNames = new HashMap<>();
        for (JSONObject r : resources) {
            if ("Medication".equals(r.optString("resourceType"))) {
                String name = conceptName(r.optJSONObject("code"));
                String id = r.optString("id", "");
                if (name != null && !id.isEmpty()) medNames.put("Medication/" + id, name);
            }
        }
        Map<String, Medication> byKey = new LinkedHashMap<>();
        for (JSONObject r : resources) {
            String type = r.optString("resourceType");
            boolean statement = "MedicationStatement".equals(type);
            boolean request = "MedicationRequest".equals(type);
            if (!statement && !request) continue;
            if (SKIP_STATUS.contains(r.optString("status"))) continue;

            String name = conceptName(r.optJSONObject("medicationCodeableConcept"));
            JSONObject ref = r.optJSONObject("medicationReference");
            if (name == null && ref != null) {
                String display = ref.optString("display", "").trim();
                name = !display.isEmpty() ? display : medNames.get(ref.optString("reference", ""));
            }
            if (name == null) continue;

            String dose = firstText(r.optJSONArray(statement ? "dosage" : "dosageInstruction"));
            JSONObject period;
            if (statement) {
                period = r.optJSONObject("effectivePeriod");
            } else {
                JSONObject dr = r.optJSONObject("dispenseRequest");
                period = dr == null ? null : dr.optJSONObject("validityPeriod");
            }
            String end = period == null ? null : datePart(period.optString("end", ""));

            String key = name.toLowerCase(Locale.ROOT) + "|" + dose.toLowerCase(Locale.ROOT);
            if (!byKey.containsKey(key)) byKey.put(key, new Medication(name, dose, Collections.<String>emptyList(), end));
        }
        List<Medication> out = new ArrayList<>(byKey.values());
        out.sort((a, b) -> a.name.compareToIgnoreCase(b.name));
        return out;
    }

    static String conceptName(JSONObject concept) {
        if (concept == null) return null;
        String text = concept.optString("text", "").trim();
        if (!text.isEmpty()) return text;
        JSONArray coding = concept.optJSONArray("coding");
        if (coding == null) return null;
        for (int i = 0; i < coding.length(); i++) {
            JSONObject c = coding.optJSONObject(i);
            if (c == null) continue;
            String d = c.optString("display", "").trim();
            if (!d.isEmpty()) return d;
        }
        return null;
    }

    static String firstText(JSONArray arr) {
        if (arr == null) return "";
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            String t = o.optString("text", "").trim();
            if (!t.isEmpty()) return t;
        }
        return "";
    }

    static String datePart(String s) {
        if (s == null || s.length() < 10) return null;
        String d = s.substring(0, 10);
        return d.matches("\\d{4}-\\d{2}-\\d{2}") ? d : null;
    }
}
