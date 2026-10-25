package com.careloop.patient.core.api;

import com.careloop.patient.core.json.Js;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.List;

/** Request bodies for the small calls: enroll, profile, push token, and stop sharing. */
public final class Bodies {
    private Bodies() {}

    /** The enroll code as the server expects it: trimmed and uppercase. */
    public static String normalizeCode(String code) {
        return code == null ? "" : code.trim().toUpperCase(java.util.Locale.ROOT);
    }

    /** POST /v1/enroll. The app version goes in the X-App-Version header. */
    public static JSONObject enroll(String code) throws JSONException {
        return new JSONObject().put("code", normalizeCode(code));
    }

    /**
     * The Backend's answer to enroll. It holds no token (the Firebase sign-in is the token) and no care plan:
     * the app fetches the plan next, with GET /v1/me/care-plan.
     */
    public static final class EnrollResult {
        public final String patientName;
        public final List<String> conditions;
        public final int monitoringDays;

        public EnrollResult(String patientName, List<String> conditions, int monitoringDays) {
            this.patientName = patientName;
            this.conditions = conditions;
            this.monitoringDays = monitoringDays;
        }

        public static EnrollResult parse(JSONObject o) throws JSONException {
            String name = Js.str(o, "patient_name");
            if (name == null) throw new JSONException("patient_name missing");
            return new EnrollResult(name, Js.strings(o, "conditions"), Js.integer(o, "monitoring_days", 0));
        }
    }

    /** PATCH /v1/me/profile with only the fields that changed. The phone may change only these three. */
    public static JSONObject profile(String preferredName, String phone, String email) throws JSONException {
        JSONObject o = new JSONObject();
        Js.putIfPresent(o, "preferred_name", preferredName);
        Js.putIfPresent(o, "phone", phone);
        Js.putIfPresent(o, "email", email);
        if (o.length() == 0) throw new IllegalArgumentException("nothing to update");
        return o;
    }

    /** POST /v1/me/push-token. The Backend reads push_token; platform is extra. */
    public static JSONObject pushToken(String fcmToken) throws JSONException {
        JSONObject o = new JSONObject();
        o.put("push_token", fcmToken);
        o.put("platform", "android");
        return o;
    }

    /** POST /v1/me/stop-sharing. */
    public static JSONObject stopSharing() throws JSONException {
        return new JSONObject().put("reason", "patient_choice");
    }
}
