package com.careloop.patient.core.sync;

import com.careloop.patient.core.api.ApiError;

/** What the app does after a call, from the contract's error table. */
public final class CallOutcome {
    private CallOutcome() {}

    public static final int OK = 0;              // 2xx (or 304): continue
    public static final int RETRY = 1;           // network, 5xx, 3xx: retry with backoff, keep the outbox
    public static final int WAIT = 2;            // 429: wait for Retry-After
    public static final int SPLIT = 3;           // 413: split the batch and send again
    public static final int DROP = 4;            // 400, 404, 422 and other 4xx: do not retry this call
    public static final int ENROLL_AGAIN = 5;    // 401, or 403 NOT_ENROLLED
    public static final int ENDED = 6;           // ENROLLMENT_ENDED (403 from the Backend): same clean-up as Stop sharing

    /** status is the HTTP status, or 0 for a network failure. */
    public static int of(int status, String errorCode) {
        if (status == 0) return RETRY;
        if (status >= 200 && status < 300 || status == 304) return OK;
        if (status == 401) return ApiError.ENROLLMENT_ENDED.equals(errorCode) ? ENDED : ENROLL_AGAIN;
        // The Backend answers 403 for a sign-in that is not linked to a patient, or whose monitoring has ended.
        // Any other 403 (for example a call this patient's condition does not allow) is a call to drop.
        if (status == 403 && ApiError.ENROLLMENT_ENDED.equals(errorCode)) return ENDED;
        if (status == 403 && ApiError.NOT_ENROLLED.equals(errorCode)) return ENROLL_AGAIN;
        if (status == 413) return SPLIT;
        if (status == 429) return WAIT;
        if (status >= 500) return RETRY;
        // Only a 4xx says the call itself is wrong. A redirect or any other status comes from something in the
        // way (a captive portal, a proxy, a wrong base URL), so the outbox is kept and sent again later.
        if (status >= 400 && status < 500) return DROP;
        return RETRY;
    }
}
