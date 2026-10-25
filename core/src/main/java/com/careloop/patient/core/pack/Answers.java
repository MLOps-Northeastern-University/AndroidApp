package com.careloop.patient.core.pack;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The patient's answers to the check-in, keyed by question id. A choice answer is a String, a multi
 * answer a List of Strings, a number answer a Double, and a text answer a String.
 */
public final class Answers {
    public static final int MAX_TEXT = 500;

    private final Map<String, Object> values = new LinkedHashMap<>();

    public void set(String questionId, Object value) {
        if (value == null) values.remove(questionId); else values.put(questionId, value);
    }

    public Object get(String questionId) { return values.get(questionId); }

    public boolean has(String questionId) { return values.containsKey(questionId); }

    public Map<String, Object> asMap() { return Collections.unmodifiableMap(values); }

    /** Facts for the safety rules: each answer as answers.&lt;id&gt;. */
    public Map<String, Object> facts() {
        Map<String, Object> out = new LinkedHashMap<>();
        for (Map.Entry<String, Object> e : values.entrySet()) out.put("answers." + e.getKey(), e.getValue());
        return out;
    }

    /** Question ids that are unanswered or whose answer does not fit the question. Empty means ready to send. */
    public List<String> problems(List<Question> questions) {
        List<String> out = new ArrayList<>();
        for (Question q : questions) if (!valid(q, values.get(q.id))) out.add(q.id);
        return out;
    }

    static boolean valid(Question q, Object v) {
        if (v == null) return false;
        switch (q.type) {
            case Question.CHOICE:
                return v instanceof String && q.options.contains(v);
            case Question.MULTI: {
                if (!(v instanceof List) || ((List<?>) v).isEmpty()) return false;
                for (Object x : (List<?>) v) if (!q.options.contains(x)) return false;
                return true;
            }
            case Question.NUMBER: {
                if (!(v instanceof Number)) return false;
                double d = ((Number) v).doubleValue();
                return (q.min == null || d >= q.min) && (q.max == null || d <= q.max);
            }
            case Question.TEXT:
                return v instanceof String && !((String) v).trim().isEmpty() && ((String) v).length() <= MAX_TEXT;
            case Question.SCALE_0_3: {
                if (!(v instanceof Number)) return false;
                double d = ((Number) v).doubleValue();
                return d == Math.rint(d) && d >= 0 && d <= 3;
            }
            case Question.YES_NO:
                return v instanceof Boolean;
            default:
                return false;
        }
    }

    /** The answers for one pack's questions, as the "answers" object of a response. */
    public JSONObject toJson(Pack pack) throws JSONException {
        JSONObject o = new JSONObject();
        for (Question q : pack.questions) {
            Object v = values.get(q.id);
            if (v == null) continue;
            if (v instanceof List) {
                JSONArray a = new JSONArray();
                for (Object x : (List<?>) v) a.put(x);
                o.put(q.id, a);
            } else if (v instanceof Double && ((Double) v) == Math.rint((Double) v)) {
                o.put(q.id, ((Double) v).longValue());
            } else {
                o.put(q.id, v);
            }
        }
        return o;
    }
}
