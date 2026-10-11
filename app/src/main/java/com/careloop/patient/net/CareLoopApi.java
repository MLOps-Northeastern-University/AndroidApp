package com.careloop.patient.net;

import com.careloop.patient.core.DailySummary;
import com.careloop.patient.core.Finding;
import com.careloop.patient.data.RecoveryRepository;

import java.util.List;
import java.util.Map;

public interface CareLoopApi {
    EnrollResult enroll(String code) throws ApiException;   // 404 -> ApiException(404)
    void uploadSummaries(String enrollmentId, String token, List<DailySummary> summaries) throws ApiException;
    void uploadFindings(String enrollmentId, String token, List<Finding> findings) throws ApiException;
    void uploadCheckIn(String enrollmentId, String token, long createdAtMs,
                       Map<String, Integer> answers, String mode, int outcome) throws ApiException;
    void uploadDoses(String enrollmentId, String token, List<RecoveryRepository.PendingDose> doses) throws ApiException;
    String fetchReviewedAt(String enrollmentId, String token) throws ApiException;   // null when not reviewed
    void closeEnrollment(String enrollmentId, String token, String reason) throws ApiException;
}
