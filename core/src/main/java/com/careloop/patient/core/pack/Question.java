package com.careloop.patient.core.pack;

import com.careloop.patient.core.json.Js;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** One question in a pack's questionnaire. */
public final class Question {
    public static final String CHOICE = "choice";   // one option, answer is a string
    public static final String MULTI = "multi";     // any options, answer is a list of strings
    public static final String NUMBER = "number";   // answer is a number between min and max
    public static final String TEXT = "text";       // free text, at most 500 characters
    public static final String SCALE_0_3 = "scale_0_3";   // the Backend's: a whole number from 0 (none) to 3 (a lot)
    public static final String YES_NO = "yes_no";         // the Backend's: true or false

    public final String id;
    public final String type;
    public final String text;
    public final List<String> options;
    public final Double min;   // number questions only, may be null
    public final Double max;
    public final String unit;  // number questions only, may be null
    /** A choice question's score for each option, in order (kinesia -3 to 3); null where an option has none. Empty when unscored. */
    public final List<Integer> scores;

    public Question(String id, String type, String text, List<String> options, Double min, Double max, String unit) {
        this(id, type, text, options, min, max, unit, null);
    }

    public Question(String id, String type, String text, List<String> options, Double min, Double max, String unit,
                    List<Integer> scores) {
        this.id = id;
        this.type = type == null ? CHOICE : type;
        this.text = text == null ? "" : text;
        this.options = options == null ? Collections.<String>emptyList() : options;
        this.min = min;
        this.max = max;
        this.unit = unit;
        this.scores = scores == null || scores.size() != this.options.size() ? Collections.<Integer>emptyList()
                : Collections.unmodifiableList(new ArrayList<>(scores));
    }

    public static Question parse(JSONObject o) {
        return new Question(Js.str(o, "id"), Js.str(o, "type"), Js.str(o, "text"), Js.strings(o, "options"),
                Js.num(o, "min"), Js.num(o, "max"), Js.str(o, "unit"), scores(o));
    }

    private static List<Integer> scores(JSONObject o) {
        org.json.JSONArray a = Js.arr(o, "scores");
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) out.add(a.isNull(i) ? null : a.optInt(i));
        return out;
    }

    /** The option with this score, or null. */
    public String optionScored(Integer score) {
        for (int i = 0; i < scores.size(); i++) {
            if (score == null ? scores.get(i) == null : score.equals(scores.get(i))) return options.get(i);
        }
        return null;
    }

    /** True for a type this app can render. Unknown types are left out of the check-in. */
    public boolean isSupported() {
        if (CHOICE.equals(type) || MULTI.equals(type)) return !options.isEmpty();
        return NUMBER.equals(type) || TEXT.equals(type) || SCALE_0_3.equals(type) || YES_NO.equals(type);
    }
}
