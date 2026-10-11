package com.careloop.patient.core.api;

import com.careloop.patient.core.json.Js;
import com.careloop.patient.core.plan.CarePlan;

import org.json.JSONException;
import org.json.JSONObject;

/** Request bodies for the small calls: enroll, profile, push token, and stop sharing. */
public final class Bodies {
    private Bodies() {}

    /** The enroll code as the server expects it: trimmed and uppercase. */
    public static String normalizeCode(String code) {
        return code == null ? "" : code.trim().toUpperCase(java.util.Locale.ROOT);
    }

    /** POST /v1/enroll. */
    public static JSONObject enroll(String code, String osVersion, String appVersion) throws JSONException {
        JSONObject device = new JSONObject();
        device.put("platform", "android");
        device.put("os_version", osVersion);
        device.put("app_version", appVersion);
        JSONObject o = new JSONObject();
        o.put("code", normalizeCode(code));
        o.put("device", device);
        return o;
    }

    public static final class EnrollResult {
        public final String patientToken;
        public final JSONObject carePlanJson;
        public final CarePlan carePlan;

        public EnrollResult(String patientToken, JSONObject carePlanJson, CarePlan carePlan) {
            this.patientToken = patientToken;
            this.carePlanJson = carePlanJson;
            this.carePlan = carePlan;
        }

        public static EnrollResult parse(JSONObject o) throws JSONException {
            String token = Js.str(o, "patient_token");
            if (token == null || token.isEmpty()) throw new JSONException("patient_token missing");
            JSONObject plan = Js.obj(o, "care_plan");
            return new EnrollResult(token, plan, CarePlan.parse(plan));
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

    /** POST /v1/me/push-token. */
    public static JSONObject pushToken(String fcmToken) throws JSONException {
        JSONObject o = new JSONObject();
        o.put("fcm_token", fcmToken);
        o.put("platform", "android");
        return o;
    }

    /** POST /v1/me/stop-sharing. */
    public static JSONObject stopSharing() throws JSONException {
        return new JSONObject().put("reason", "patient_choice");
    }
}
