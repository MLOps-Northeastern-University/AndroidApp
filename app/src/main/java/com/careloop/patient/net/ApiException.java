package com.careloop.patient.net;

public class ApiException extends Exception {
    public static final int NETWORK = -1;
    public static final int BAD_RESPONSE = -2;

    /** HTTP status, or NETWORK / BAD_RESPONSE. */
    public final int code;

    public ApiException(int code, String message) {
        super(message);
        this.code = code;
    }

    public boolean isRetryable() {
        return code == NETWORK || code >= 500;
    }
}
