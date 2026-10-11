package com.careloop.patient.core.pack;

import com.careloop.patient.core.json.Js;

import org.json.JSONObject;

/**
 * A fixed check the phone runs with no network, for example {"when": "glucose_mg_dl > 300",
 * "show": "call_care_team"}. The expression grammar is in SafetyRuleEvaluator.
 */
public final class SafetyRule {
    public static final String SHOW_CALL_911 = "call_911";
    public static final String SHOW_CALL_CARE_TEAM = "call_care_team";
    public static final String SHOW_INFO = "info";

    public final String id;
    public final String when;
    public final String show;
    public final String title;    // optional text from the pack; the app has defaults per "show"
    public final String message;  // optional

    public SafetyRule(String id, String when, String show, String title, String message) {
        this.id = id;
        this.when = when == null ? "" : when;
        this.show = show == null ? SHOW_INFO : show;
        this.title = title;
        this.message = message;
    }

    public static SafetyRule parse(JSONObject o) {
        return new SafetyRule(Js.str(o, "id"), Js.str(o, "when"), Js.str(o, "show"), Js.str(o, "title"),
                Js.str(o, "message"));
    }

    /** Emergency rules outrank care-team rules, which outrank information. */
    public int urgency() {
        if (SHOW_CALL_911.equals(show)) return 3;
        if (SHOW_CALL_CARE_TEAM.equals(show)) return 2;
        return 1;
    }
}
