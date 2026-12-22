package com.alexu.dispatch.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Phase 1 default AssignmentListener.
 * Phase 2 will add a WebSocket-backed AssignmentListener bean without modifying core services.
 */
@Component
public class LoggingAssignmentListener implements AssignmentListener {

    private static final Logger log = LoggerFactory.getLogger(LoggingAssignmentListener.class);

    @Override
    public void onIncidentAssigned(AssignmentEvent event) {
        log.info("EVENT[INCIDENT_ASSIGNED] assignmentId={} incidentId={} operatorId={} at={}",
                event.assignmentId(), event.incidentId(), event.operatorId(), event.occurredAt());
    }

    @Override
    public void onAssignmentArrived(AssignmentEvent event) {
        log.info("EVENT[ASSIGNMENT_ARRIVED] assignmentId={} incidentId={} operatorId={} at={}",
                event.assignmentId(), event.incidentId(), event.operatorId(), event.occurredAt());
    }

    @Override
    public void onAssignmentResolved(AssignmentEvent event) {
        log.info("EVENT[ASSIGNMENT_RESOLVED] assignmentId={} incidentId={} operatorId={} at={}",
                event.assignmentId(), event.incidentId(), event.operatorId(), event.occurredAt());
    }
}
