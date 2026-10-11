package com.mednova.patient.sync;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import com.mednova.patient.Config;
import com.mednova.patient.Prefs;
import com.mednova.patient.core.DailySummary;
import com.mednova.patient.core.Finding;
import com.mednova.patient.crypto.VaultException;
import com.mednova.patient.data.CarePlan;
import com.mednova.patient.data.RecoveryRepository;
import com.mednova.patient.net.ApiException;
import com.mednova.patient.net.ApiProvider;
import com.mednova.patient.net.MednovaApi;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class UploadWorker extends Worker {
    public UploadWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    /** v2 endpoints. A server without them (404) or any other error never turns the result into retry or failure. */
    private static void uploadDosesAndStatus(Context ctx, RecoveryRepository repo, MednovaApi api, CarePlan plan) {
        try {
            long startedMs = System.currentTimeMillis();
            List<RecoveryRepository.PendingDose> doses = repo.getPendingDosesSync();
            if (!doses.isEmpty()) {
                api.uploadDoses(plan.enrollmentId, plan.token, doses);
                List<Long> ids = new ArrayList<>();
                for (RecoveryRepository.PendingDose d : doses) ids.add(d.id);
                repo.markDosesUploadedSync(ids, startedMs);
            }
        } catch (ApiException e) {
            if (e.code == 404) {
                Log.w(Config.TAG, "medicine endpoint unavailable");
            } else {
                Log.w(Config.TAG, "medicine upload deferred: " + e.code);
            }
        }
        try {
            Prefs.get(ctx).setReviewedAt(api.fetchReviewedAt(plan.enrollmentId, plan.token));
        } catch (ApiException e) {
            Log.w(Config.TAG, "review status unavailable: " + e.code);
        }
    }

    @NonNull
    @Override
    public Result doWork() {
        Context ctx = getApplicationContext();
        if (Prefs.get(ctx).isShredDone()) return Result.success();
        RecoveryRepository repo = RecoveryRepository.get(ctx);
        MednovaApi api = ApiProvider.get(ctx);
        try {
            CarePlan plan = repo.getCarePlanSync();
            if (plan == null) return Result.success();

            long uploadStartedMs = System.currentTimeMillis();
            List<DailySummary> summaries = repo.getPendingSummariesSync();
            if (!summaries.isEmpty()) {
                api.uploadSummaries(plan.enrollmentId, plan.token, summaries);
                List<LocalDate> dates = new ArrayList<>();
                for (DailySummary s : summaries) dates.add(s.date);
                repo.markSummariesUploadedSync(dates, uploadStartedMs);
            }

            List<RecoveryRepository.PendingFinding> pending = repo.getPendingFindingsSync();
            if (!pending.isEmpty()) {
                List<Finding> findings = new ArrayList<>();
                List<Long> ids = new ArrayList<>();
                for (RecoveryRepository.PendingFinding p : pending) {
                    findings.add(p.finding);
                    ids.add(p.id);
                }
                api.uploadFindings(plan.enrollmentId, plan.token, findings);
                repo.markFindingsUploadedSync(ids);
            }

            for (RecoveryRepository.PendingCheckIn c : repo.getPendingCheckInsSync()) {
                api.uploadCheckIn(plan.enrollmentId, plan.token, c.createdAtMs, c.answers, c.mode, c.outcome);
                repo.markCheckInsUploadedSync(Collections.singletonList(c.id));
            }
            uploadDosesAndStatus(ctx, repo, api, plan);
            Log.i(Config.TAG, "upload done: summaries=" + summaries.size() + " findings=" + pending.size());
            return Result.success();
        } catch (ApiException e) {
            if (e.isRetryable()) return Result.retry();
            Log.w(Config.TAG, "upload rejected: HTTP " + e.code);
            return Result.failure();
        } catch (VaultException e) {
            Log.w(Config.TAG, "upload stopped: " + e.getClass().getSimpleName());
            return Result.success();
        }
    }
}
