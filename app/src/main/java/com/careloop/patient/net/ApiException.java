package com.careloop.patient.net;

import com.careloop.patient.core.sync.CallOutcome;

/** A call that did not succeed. The message never holds health data; it is the contract code or a status. */
public final class ApiException extends Exception {
    public static final int NO_RESPONSE = 0;     // network error or timeout
    public static final int BAD_RESPONSE = -1;   // a 2xx body that was not the contract shape

    public final int status;
    public final String code;               // the contract error code, or null
    public final long retryAfterSeconds;    // from Retry-After on a 429, or -1

    public ApiException(int status, String code, String message, long retryAfterSeconds) {
        super(message);
        this.status = status;
        this.code = code;
        this.retryAfterSeconds = retryAfterSeconds;
    }

    /** What to do next, per the contract's error table. */
    public int outcome() {
        if (status == NO_RESPONSE || status == BAD_RESPONSE) return CallOutcome.RETRY;
        return CallOutcome.of(status, code);
    }

    /** For logs: a status and a code, nothing else. */
    public String brief() {
        return status + (code == null ? "" : " " + code);
    }
}
