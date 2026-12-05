package com.alexu.dispatch.service;

import java.time.Instant;

/**
 * Post-commit hook for real-time notifications (Phase 2 WebSockets / PubSub).
 * Implementations are invoked ONLY after the database transaction has committed.
 */
public interface AssignmentListener {

    record AssignmentEvent(
            long assignmentId,
            long incidentId,
            long operatorId,
            Instant occurredAt
    ) {
    }

    default void onIncidentAssigned(AssignmentEvent event) {
    }

    default void onAssignmentArrived(AssignmentEvent event) {
    }

    default void onAssignmentResolved(AssignmentEvent event) {
    }
}
