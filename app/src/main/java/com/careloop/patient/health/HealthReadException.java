package com.careloop.patient.health;

public final class HealthReadException extends RuntimeException {
    public static final int NO_PERMISSION = -100;
    public static final int TIMEOUT = -101;
    public static final int INTERRUPTED = -102;
    public static final int UNKNOWN = -103;

    /** One of the constants above, or a HealthConnectException error code. */
    public final int code;

    public HealthReadException(int code, Throwable cause) {
        super("health read failed: " + code, cause);
        this.code = code;
    }
}
