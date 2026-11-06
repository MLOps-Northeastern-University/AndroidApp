package com.careloop.patient.core.pack;

import com.careloop.patient.core.json.Js;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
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
    public final String period;               // the questionnaire's "period": "hour" when it asks about one hour

    /** A questionnaire that asks about the last full hour ("how was your movement in the last full hour?"). */
    public static final String PERIOD_HOUR = "hour";

    public Pack(String id, int version, List<String> metrics, String ask, List<Question> questions,
                List<SafetyRule> safetyRules, String modelFamily, Map<String, Nudge> nudges) {
        this(id, version, metrics, ask, questions, safetyRules, modelFamily, nudges, null);
    }

    public Pack(String id, int version, List<String> metrics, String ask, List<Question> questions,
                List<SafetyRule> safetyRules, String modelFamily, Map<String, Nudge> nudges, String period) {
        this.id = id;
        this.version = version;
        this.metrics = Collections.unmodifiableList(new ArrayList<>(metrics));
        this.ask = ask;
        this.askTime = parseAskTime(ask);
        this.questions = Collections.unmodifiableList(new ArrayList<>(questions));
        this.safetyRules = Collections.unmodifiableList(new ArrayList<>(safetyRules));
        this.modelFamily = modelFamily;
        this.nudges = Collections.unmodifiableMap(new LinkedHashMap<>(nudges));
        this.period = period;
    }

    public boolean asksAboutOneHour() {
        return PERIOD_HOUR.equals(period);
    }

    /**
     * The UTC hour an hourly pack's answers and predictions are about: the last full hour before {@code at}
     * (13:00 for anything from 14:00 to 14:59). The Backend matches a check-in to a prediction on this hour.
     */
    public static Instant lastFullHour(Instant at) {
        return at.truncatedTo(ChronoUnit.HOURS).minus(Duration.ofHours(1));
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
                questions, rules, Js.str(o, "model"), nudges, Js.str(q, "period"));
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
