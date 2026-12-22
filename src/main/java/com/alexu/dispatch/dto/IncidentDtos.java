package com.alexu.dispatch.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;

public final class IncidentDtos {

    private IncidentDtos() {
    }

    public record CreateIncidentRequest(
            @NotNull(message = "latitude is required")
            @DecimalMin(value = "-90.0", message = "latitude must be >= -90")
            @DecimalMax(value = "90.0", message = "latitude must be <= 90")
            Double latitude,

            @NotNull(message = "longitude is required")
            @DecimalMin(value = "-180.0", message = "longitude must be >= -180")
            @DecimalMax(value = "180.0", message = "longitude must be <= 180")
            Double longitude,

            @NotNull(message = "severity is required")
            @Min(value = 1, message = "severity must be between 1 and 5")
            @Max(value = 5, message = "severity must be between 1 and 5")
            Integer severity,

            @NotBlank(message = "description is required")
            @Size(max = 255, message = "description must be at most 255 characters")
            String description
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record AssignedOperatorSummary(
            long assignmentId,
            long operatorId,
            String operatorName,
            String operatorStatus,
            Double operatorLatitude,
            Double operatorLongitude,
            LocalDateTime assignedAt,
            LocalDateTime arrivedAt,
            LocalDateTime resolvedAt
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record IncidentResponse(
            long incidentId,
            long citizenId,
            double latitude,
            double longitude,
            int severity,
            String description,
            String status,
            LocalDateTime createdAt,
            LocalDateTime virtualCreatedAt,
            double effectivePriority,
            AssignedOperatorSummary assignment
    ) {
    }
}
