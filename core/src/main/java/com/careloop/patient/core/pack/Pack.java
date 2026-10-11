package com.careloop.patient.core.pack;

import com.careloop.patient.core.json.Js;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A condition pack: everything that differs between diseases, in one versioned JSON file. The app uses
 * the metrics (what to read from Health Connect), the questionnaire, the safety rules, the model family,
 * and the nudge texts. The score weights are for the server; the app ignores them.
 */
public final class Pack {
    public final String id;
    public final int version;
    public final List<String> metrics;        // contract metric names; "sleep" is read as "sleep_session"
    public final String ask;                  // raw, for example "daily 20:00"
    public final LocalTime askTime;           // parsed from "daily HH:MM", null otherwise
    public final List<Question> questions;
    public final List<SafetyRule> safetyRules;
    public final String modelFamily;          // may be null
    public final Map<String, Nudge> nudges;   // key: a model output name or a rule id

    public Pack(String id, int version, List<String> metrics, String ask, List<Question> questions,
                List<SafetyRule> safetyRules, String modelFamily, Map<String, Nudge> nudges) {
        this.id = id;
        this.version = version;
        this.metrics = Collections.unmodifiableList(new ArrayList<>(metrics));
        this.ask = ask;
        this.askTime = parseAskTime(ask);
        this.questions = Collections.unmodifiableList(new ArrayList<>(questions));
        this.safetyRules = Collections.unmodifiableList(new ArrayList<>(safetyRules));
        this.modelFamily = modelFamily;
        this.nudges = Collections.unmodifiableMap(new LinkedHashMap<>(nudges));
    }

    public static Pack parse(JSONObject o) {
        JSONObject q = Js.obj(o, "questionnaire");
        List<Question> questions = new ArrayList<>();
        JSONArray qa = Js.arr(q, "questions");
        for (int i = 0; i < qa.length(); i++) questions.add(Question.parse(qa.optJSONObject(i)));
        List<SafetyRule> rules = new ArrayList<>();
        JSONArray ra = Js.arr(o, "safety_rules");
        for (int i = 0; i < ra.length(); i++) rules.add(SafetyRule.parse(ra.optJSONObject(i)));
        Map<String, Nudge> nudges = new LinkedHashMap<>();
        JSONObject n = Js.obj(o, "nudges");
        if (n != null) {
            Iterator<String> keys = n.keys();
            while (keys.hasNext()) {
                String k = keys.next();
                JSONObject v = n.optJSONObject(k);
                if (v != null) nudges.put(k, Nudge.parse(v));
            }
        }
        return new Pack(Js.str(o, "id"), Js.integer(o, "version", 1), Js.strings(o, "metrics"), Js.str(q, "ask"),
                questions, rules, Js.str(o, "model"), nudges);
    }

    /** "daily 20:00" gives 20:00. Anything else gives null. */
    static LocalTime parseAskTime(String ask) {
        if (ask == null) return null;
        String[] parts = ask.trim().split("\\s+");
        if (parts.length == 2 && "daily".equals(parts[0])) {
            try {
                return LocalTime.parse(parts[1].length() == 4 ? "0" + parts[1] : parts[1]);
            } catch (RuntimeException e) {
                return null;
            }
        }
        return null;
    }
}
