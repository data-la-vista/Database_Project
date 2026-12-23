package com.alexu.dispatch.websockets.event;

public record IncidentUpdatedEvent(
        long incidentId,
        long citizenUserId,
        Long operatorUserId, // nullable if still unassigned
        String status,
        double lat,
        double lng,
        int severity
) {}
