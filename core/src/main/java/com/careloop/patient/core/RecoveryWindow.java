package com.careloop.patient.core;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

public final class RecoveryWindow {
    public static final int STATE_NOT_STARTED = 0;
    public static final int STATE_ACTIVE = 1;
    public static final int STATE_EXPIRED = 2;

    public final LocalDate dischargeDate;
    public final int lengthDays;

    public RecoveryWindow(LocalDate dischargeDate, int lengthDays) {
        if (dischargeDate == null) throw new IllegalArgumentException("dischargeDate is null");
        if (lengthDays < 1 || lengthDays > 120) {
            throw new IllegalArgumentException("lengthDays out of range: " + lengthDays);
        }
        this.dischargeDate = dischargeDate;
        this.lengthDays = lengthDays;
    }

    /** Last monitored day, inclusive. */
    public LocalDate endDate() { return dischargeDate.plusDays(lengthDays - 1L); }

    /** The day the vault is shredded: the day after endDate. */
    public LocalDate shredDate() { return endDate().plusDays(1); }

    /** 1-based. Day 1 is the discharge date. May be below 1 or above lengthDays. */
    public int dayNumber(LocalDate today) {
        return (int) ChronoUnit.DAYS.between(dischargeDate, today) + 1;
    }

    public int daysLeft(LocalDate today) {
        return (int) Math.max(0L, ChronoUnit.DAYS.between(today, endDate()));
    }

    public int state(LocalDate today) {
        if (today.isBefore(dischargeDate)) return STATE_NOT_STARTED;
        if (today.isAfter(endDate())) return STATE_EXPIRED;
        return STATE_ACTIVE;
    }
}
