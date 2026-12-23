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

    public record ResponseTimeStats(
            long arrivedCount,
            Double avgResponseTimeSec,
            Long minResponseTimeSec,
            Long maxResponseTimeSec,
            long assignedCount,
            Double avgDispatchWaitSec,
            Long minDispatchWaitSec,
            Long maxDispatchWaitSec,
            long resolvedCount,
            Double avgResolutionTimeSec,
            Long minResolutionTimeSec,
            Long maxResolutionTimeSec
    ) {
    }

    public record SeverityResponseTimeStats(
            int severity,
            long totalIncidents,
            long arrivedCount,
            Double avgResponseTimeSec,
            Long minResponseTimeSec,
            Long maxResponseTimeSec,
            Double avgDispatchWaitSec
    ) {
    }

    public record IncidentsPerHourPoint(
            String hourBucket,
            long totalIncidents,
            long pendingCount,
            long assignedCount,
            long arrivedCount,
            long resolvedCount,
            long highSeverityCount
    ) {
    }

    public record UnitUtilizationStats(
            long totalOperators,
            long offDutyOperators,
            long availableOperators,
            long busyOperators,
            long onDutyOperators,
            long activeAssignments,
            double utilizationPctOnDuty,
            double utilizationPctTotal
    ) {
    }

    public record AdminStatsResponse(
            long totalIncidents,
            Map<String, Long> incidentsByStatus,
            long totalOperators,
            Map<String, Long> operatorsByStatus,
            long activeAssignments,
            Double averageWaitTimeSeconds,
            Double pendingAverageWaitSeconds,
            long incidentsLastHour,
            ResponseTimeStats responseTime,
            List<SeverityResponseTimeStats> responseTimeBySeverity,
            List<IncidentsPerHourPoint> incidentsPerHour,
            UnitUtilizationStats unitUtilization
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
}
