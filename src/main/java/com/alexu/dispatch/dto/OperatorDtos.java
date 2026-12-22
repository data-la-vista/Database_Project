package com.alexu.dispatch.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDateTime;

public final class OperatorDtos {

    private OperatorDtos() {
    }

    public record DutyOnRequest(
            @DecimalMin(value = "-90.0", message = "latitude must be >= -90")
            @DecimalMax(value = "90.0", message = "latitude must be <= 90")
            Double latitude,

            @DecimalMin(value = "-180.0", message = "longitude must be >= -180")
            @DecimalMax(value = "180.0", message = "longitude must be <= 180")
            Double longitude
    ) {
    }

    public record DutyStatusResponse(
            long operatorId,
            String status,
            int assignmentsTriggered
    ) {
    }

    public record LocationUpdateRequest(
            @NotNull(message = "latitude is required")
            @DecimalMin(value = "-90.0", message = "latitude must be >= -90")
            @DecimalMax(value = "90.0", message = "latitude must be <= 90")
            Double latitude,

            @NotNull(message = "longitude is required")
            @DecimalMin(value = "-180.0", message = "longitude must be >= -180")
            @DecimalMax(value = "180.0", message = "longitude must be <= 180")
            Double longitude
    ) {
    }

    public record LocationUpdateResponse(
            long operatorId,
            double latitude,
            double longitude,
            String message
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ActiveAssignmentResponse(
            long assignmentId,
            long operatorId,
            long incidentId,
            String incidentStatus,
            int severity,
            String description,
            double incidentLatitude,
            double incidentLongitude,
            double effectivePriority,
            LocalDateTime incidentCreatedAt,
            LocalDateTime assignedAt,
            LocalDateTime arrivedAt
    ) {
    }

    public record AssignmentActionResponse(
            long assignmentId,
            long incidentId,
            long operatorId,
            String incidentStatus,
            String operatorStatus,
            int nextAssignmentsTriggered
    ) {
    }
}
