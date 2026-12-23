package com.alexu.dispatch.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

public final class AdminDtos {

    private AdminDtos() {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record AdminOperatorView(
            long operatorId,
            String fullName,
            String email,
            String status,
            Double latitude,
            Double longitude,
            LocalDateTime locationRecordedAt,
            Long activeAssignmentId,
            Long activeIncidentId
    ) {
    }

    public record AdminStatsResponse(
            long totalIncidents,
            Map<String, Long> incidentsByStatus,
            long totalOperators,
            Map<String, Long> operatorsByStatus,
            long activeAssignments,
            Double averageWaitTimeSeconds,
            Double pendingAverageWaitSeconds
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record DispatchAttemptResult(
            boolean assigned,
            String dispatchStatus,
            Long assignmentId,
            Long incidentId,
            Long operatorId
    ) {
        public static DispatchAttemptResult assigned(long assignmentId, long incidentId, long operatorId) {
            return new DispatchAttemptResult(true, "ASSIGNED", assignmentId, incidentId, operatorId);
        }

        public static DispatchAttemptResult none(String dispatchStatus, Long incidentId) {
            return new DispatchAttemptResult(false, dispatchStatus, null, incidentId, null);
        }
    }

    public record BatchDispatchResponse(
            int assignedCount,
            List<DispatchAttemptResult> assignments
    ) {
    }

    public record ResponseTimeMetrics(
            long assignedCount,
            long arrivedCount,
            long resolvedCount,
            Double minDispatchWaitSeconds,
            Double maxDispatchWaitSeconds,
            Double avgDispatchWaitSeconds,
            Double minResponseTimeSeconds,
            Double maxResponseTimeSeconds,
            Double avgResponseTimeSeconds,
            Double minResolutionTimeSeconds,
            Double maxResolutionTimeSeconds,
            Double avgResolutionTimeSeconds
    ) {
    }

    public record HourlyIncidentBucket(
            String hourBucket,
            long incidentCount,
            long criticalCount,
            long resolvedCount,
            Double avgSeverity
    ) {
    }

    public record FleetUtilizationMetrics(
            long totalOperators,
            long onDutyOperators,
            long busyOperators,
            long availableOperators,
            long offDutyOperators,
            double instantUtilizationPercent,
            double overallUtilizationPercent,
            double avgTimeBasedUtilizationPercent
    ) {
    }

    public record OperatorUtilizationRow(
            long operatorId,
            String fullName,
            String status,
            long totalAssignments,
            long completedAssignments,
            long activeAssignments,
            long busySeconds,
            long windowSeconds,
            double utilizationPercent
    ) {
    }

    public record AdminAnalyticsResponse(
            ResponseTimeMetrics responseTimes,
            List<HourlyIncidentBucket> incidentsPerHour,
            FleetUtilizationMetrics fleetUtilization,
            List<OperatorUtilizationRow> topOperators
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ScriptRunStatus(
            boolean running,
            String tier,
            Long pid,
            String startedAt,
            String finishedAt,
            Integer exitCode,
            List<String> recentLogs
    ) {
    }
}
