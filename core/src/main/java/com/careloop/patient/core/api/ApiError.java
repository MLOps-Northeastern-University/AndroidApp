package com.careloop.patient.core.api;

import com.careloop.patient.core.json.Js;

import org.json.JSONObject;

/** The contract's error body: {"error": {"code": "...", "message": "..."}}. */
public final class ApiError {
    public static final String BAD_JSON = "BAD_JSON";
    public static final String UNAUTHORIZED = "UNAUTHORIZED";
    public static final String ENROLLMENT_ENDED = "ENROLLMENT_ENDED";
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
        return e == null ? new ApiError(null, null) : new ApiError(Js.str(e, "code"), Js.str(e, "message"));
    }
}
