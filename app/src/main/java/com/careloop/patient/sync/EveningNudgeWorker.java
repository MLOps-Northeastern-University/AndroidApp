package com.careloop.patient.sync;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import com.careloop.patient.Config;
import com.careloop.patient.Prefs;
import com.careloop.patient.core.StepNudge;
import com.careloop.patient.data.CarePlan;
import com.careloop.patient.data.RecoveryRepository;
import com.careloop.patient.health.HealthConnectGateway;
import com.careloop.patient.health.HealthPerms;
import com.careloop.patient.notify.Notifications;
import com.careloop.patient.privacy.WindowGuard;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

public class EveningNudgeWorker extends Worker {
    public EveningNudgeWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    @NonNull
    @Override
    public Result doWork() {
        Context ctx = getApplicationContext();
        Prefs prefs = Prefs.get(ctx);
        LocalDate today = LocalDate.now();
        HealthConnectGateway gateway = new HealthConnectGateway(ctx);
        if (prefs.isShredDone() || !WindowGuard.isActive(ctx, today)
                || !gateway.isAvailable() || !gateway.hasPermission(HealthPerms.READ_IN_BACKGROUND)) {
            return Result.success();
        }
        try {
            Instant todayStart = ZonedDateTime.of(today, LocalTime.MIDNIGHT, ZoneId.systemDefault()).toInstant();
            HealthConnectGateway.StepsTotal st = gateway.sumSteps(todayStart, Instant.now());
            CarePlan plan = RecoveryRepository.get(ctx).getCarePlanSync();
            if (plan == null) return Result.success();
            long steps = (st == null || st.count == null) ? 0L : st.count;
            boolean alreadyNotified = today.equals(prefs.getLastNudgeDate());
            if (StepNudge.shouldNotify(steps, plan.stepGoal, LocalTime.now(), alreadyNotified)) {
                int shortBy = StepNudge.stepsShort(steps, plan.stepGoal);
                Notifications.showStepNudge(ctx, shortBy, plan.doctorShortName, StepNudge.walkMinutes(shortBy));
                prefs.setLastNudgeDate(today);
            }
        } catch (Exception e) {
            Log.w(Config.TAG, "evening nudge failed: " + e.getClass().getSimpleName());
        }
        return Result.success();
    }
}
