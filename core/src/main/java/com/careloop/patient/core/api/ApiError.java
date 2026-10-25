package com.careloop.patient.core.api;

import com.careloop.patient.core.json.Js;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * An error body: the contract's {"error": {"code": "...", "message": "..."}}, or FastAPI's {"detail": ...} from
 * the Backend. The Backend sends no codes yet, so its known messages are mapped to the contract's codes.
 */
public final class ApiError {
    public static final String BAD_JSON = "BAD_JSON";
    public static final String UNAUTHORIZED = "UNAUTHORIZED";
    public static final String ENROLLMENT_ENDED = "ENROLLMENT_ENDED";
    public static final String NOT_ENROLLED = "NOT_ENROLLED";           // signed in, but not linked to a patient
    public static final String ALREADY_ENROLLED = "ALREADY_ENROLLED";   // enroll with an account already linked
    public static final String INVALID_CODE = "INVALID_CODE";
    public static final String NOT_FOUND = "NOT_FOUND";
    public static final String BATCH_TOO_LARGE = "BATCH_TOO_LARGE";
    public static final String VALIDATION_FAILED = "VALIDATION_FAILED";
    public static final String RATE_LIMITED = "RATE_LIMITED";
    public static final String SERVER_ERROR = "SERVER_ERROR";

    public final String code;      // may be null when the body was not the contract shape
    public final String message;

    public ApiError(String code, String message) {
        this.code = code;
        this.message = message;
    }

    public static ApiError parse(JSONObject o) {
        JSONObject e = Js.obj(o, "error");
        if (e != null) return new ApiError(Js.str(e, "code"), Js.str(e, "message"));
        if (o != null && o.opt("detail") instanceof JSONArray) return new ApiError(VALIDATION_FAILED, null);   // a 422 field list
        String detail = Js.str(o, "detail");
        return new ApiError(codeFor(detail), detail);
    }

    /** The contract code for one of the Backend's messages (branch dhruv, app/auth.py and app/routers/), or null. */
    static String codeFor(String detail) {
        if (detail == null) return null;
        if (detail.startsWith("Missing or invalid sign-in")) return UNAUTHORIZED;
        if (detail.startsWith("This account isn't linked to a patient")) return NOT_ENROLLED;
        if (detail.startsWith("Monitoring for this account has ended")) return ENROLLMENT_ENDED;
        if (detail.startsWith("This code is invalid or has expired")) return INVALID_CODE;
        if (detail.startsWith("This account is already linked to a patient")) return ALREADY_ENROLLED;
        if (detail.equals("Not Found")) return NOT_FOUND;   // FastAPI, for a path the Backend does not have
        return null;
    }
}
