package com.careloop.patient.sync;

import android.content.Context;
import android.util.Log;

import com.careloop.patient.Config;
import com.careloop.patient.Prefs;
import com.careloop.patient.core.AdherenceRules;
import com.careloop.patient.core.AnomalyRules;
import com.careloop.patient.core.DailySummary;
import com.careloop.patient.core.Finding;
import com.careloop.patient.core.RecoveryWindow;
import com.careloop.patient.core.ReminderPlan;
import com.careloop.patient.crypto.VaultShreddedException;
import com.careloop.patient.data.CarePlan;
import com.careloop.patient.data.RecoveryRepository;
import com.careloop.patient.health.DailySummaryBuilder;
import com.careloop.patient.health.HealthConnectGateway;
import com.careloop.patient.health.HealthPerms;
import com.careloop.patient.notify.Notifications;
import com.careloop.patient.privacy.VaultShredder;
import com.careloop.patient.privacy.WindowGuard;
import com.careloop.patient.reminders.ReminderScheduler;
import com.careloop.patient.widget.WidgetUpdater;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Reads Health Connect, rebuilds daily summaries, runs the on-phone rules, and queues uploads. */
public final class SyncCoordinator {

    public static final class SyncResult {
        public int daysRebuilt;
        public int newFindings;
        public boolean skippedNoBackgroundAccess;
        public boolean shredded;
    }

    private static final SyncCoordinator INSTANCE = new SyncCoordinator();

    private SyncCoordinator() {}

    public static SyncCoordinator get() { return INSTANCE; }

    public synchronized SyncResult run(Context ctx, boolean foreground) {
        Context app = ctx.getApplicationContext();
        SyncResult result = new SyncResult();

        // 1
        Prefs prefs = Prefs.get(app);
        if (prefs.isShredDone() || !prefs.hasEnrollment()) return result;

        // 2
        LocalDate today = LocalDate.now();
        RecoveryWindow window = WindowGuard.window(app);
        int state = window.state(today);
        if (state == RecoveryWindow.STATE_EXPIRED) {
            VaultShredder.shred(app, Config.REASON_WINDOW_ENDED);
            result.shredded = true;
            return result;
        }
        if (state == RecoveryWindow.STATE_NOT_STARTED) return result;

        // 3
        HealthConnectGateway gateway = new HealthConnectGateway(app);
        boolean hasBackground = gateway.hasPermission(HealthPerms.READ_IN_BACKGROUND);
        if (!foreground && !hasBackground) {
            prefs.setBackgroundBlocked(true);
            WorkScheduler.enqueueUpload(app);
            result.skippedNoBackgroundAccess = true;
            Log.i(Config.TAG, "sync skipped: no background access");
            return result;
        }
        if (foreground) prefs.setBackgroundBlocked(!hasBackground);
        if (!gateway.isAvailable()) return result;

        // 4
        LocalDate last = prefs.getLastSyncDate();
        LocalDate from = last == null ? today.minusDays(Config.MAX_BACKFILL_DAYS - 1) : last.minusDays(1);
        LocalDate floor3 = today.minusDays(3);
        if (floor3.isBefore(from)) from = floor3;
        if (from.isBefore(window.dischargeDate)) from = window.dischargeDate;

        RecoveryRepository repo = RecoveryRepository.get(app);
        try {
            // 5
            DailySummaryBuilder builder = new DailySummaryBuilder(gateway, ZoneId.systemDefault(), repo);
            for (LocalDate d = from; !d.isAfter(today); d = d.plusDays(1)) {
                repo.upsertSummarySync(builder.build(d, Instant.now()));
                result.daysRebuilt++;
            }

            // 6
            CarePlan plan = repo.getCarePlanSync();
            if (plan == null) return result;
            List<DailySummary> recent = repo.getSummariesSync(today.minusDays(Config.RULE_LOOKBACK_DAYS - 1), today);
            List<Finding> findings = AnomalyRules.evaluate(recent, plan.baseline, today);
            String promptCode = null;
            for (Finding f : findings) {
                if (repo.insertFindingIfNewSync(f)) {
                    result.newFindings++;
                    if (promptCode == null && Finding.promptsCheckIn(f.code)) promptCode = f.code;
                }
            }

            // 6b. Medicine adherence (doses marked taken in the Care tab or from a reminder).
            LocalDateTime nowDt = LocalDateTime.now();
            List<ReminderPlan.Dose> expectedToday = ReminderPlan.dosesFor(today, plan.medications);
            List<ReminderPlan.Dose> expectedYesterday = today.minusDays(1).isBefore(window.dischargeDate)
                    ? Collections.<ReminderPlan.Dose>emptyList()
                    : ReminderPlan.dosesFor(today.minusDays(1), plan.medications);
            List<AdherenceRules.DoseRecord> records = repo.getDoseRecordsSync(today.minusDays(1), today);
            Finding missed = AdherenceRules.evaluate(nowDt, expectedYesterday, expectedToday, records, prefs.getSlotTimes());
            if (missed != null && repo.insertFindingIfNewSync(missed)) result.newFindings++;

            // 7
            if (promptCode != null && !today.equals(prefs.getLastCheckInPromptDate()) && !repo.hasCheckInOnSync(today)) {
                prefs.setCheckInPending(true);
                prefs.setCheckInReason(promptCode);
                prefs.setLastCheckInPromptDate(today);
                Notifications.showCheckInPrompt(app);
            }

            // 8
            if (window.daysLeft(today) <= Config.ENDING_NOTICE_DAYS && !prefs.isEndingNotified()) {
                String end = window.endDate().format(DateTimeFormatter.ofPattern("MMM d", Locale.getDefault()));
                Notifications.showWindowEnding(app, end);
                prefs.setEndingNotified(true);
            }
        } catch (VaultShreddedException e) {
            Log.w(Config.TAG, "sync stopped: vault shredded");
            return result;
        }

        // 9
        prefs.setLastSyncMs(System.currentTimeMillis());
        prefs.setLastSyncDate(today);

        // 9b, 9c
        ReminderScheduler.scheduleNext48h(app);
        WidgetUpdater.updateAll(app);

        // 10
        WorkScheduler.enqueueUpload(app);
        Log.i(Config.TAG, "sync done: days=" + result.daysRebuilt + " findings=" + result.newFindings);
        return result;
    }
}
