package com.alexu.dispatch.websockets.event;

public record AssignmentCreatedEvent(
        long incidentId,
        long operatorUserId,
        long citizenUserId,
        double lat,
        double lng,
        int severity,
        String description
) {}
