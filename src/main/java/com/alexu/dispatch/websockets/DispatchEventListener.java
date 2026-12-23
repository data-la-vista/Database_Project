package com.alexu.dispatch.websockets;

import com.alexu.dispatch.websockets.event.AssignmentCreatedEvent;
import com.alexu.dispatch.websockets.event.IncidentUpdatedEvent;
import com.alexu.dispatch.websockets.event.OperatorLocationEvent;
import com.alexu.dispatch.websockets.event.OperatorStatusEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Slf4j
@Component
public class DispatchEventListener {

    private final RealtimePublisher realtimePublisher;

    public DispatchEventListener(RealtimePublisher realtimePublisher) {
        this.realtimePublisher = realtimePublisher;
    }
// ok this annotation is like i wont do unless i recive commited transaction
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onAssignmentCreated(AssignmentCreatedEvent event) {
        log.debug("Pushing assignment: incidentId={} -> operatorUserId={}", event.incidentId(), event.operatorUserId());
        realtimePublisher.pushToOperator(event.operatorUserId(), "ASSIGNMENT_CREATED", event);
        realtimePublisher.pushToCitizen(event.citizenUserId(), "INCIDENT_UPDATED", event);
        realtimePublisher.broadcastToAdmins("ASSIGNMENT_CREATED", event);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onIncidentUpdated(IncidentUpdatedEvent event) {
        realtimePublisher.pushToCitizen(event.citizenUserId(), "INCIDENT_UPDATED", event);
        realtimePublisher.broadcastToAdmins("INCIDENT_UPDATED", event);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onOperatorLocation(OperatorLocationEvent event) {
        realtimePublisher.broadcastToAdmins("OPERATOR_LOCATION", event);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onOperatorStatus(OperatorStatusEvent event) {
        realtimePublisher.broadcastToAdmins("OPERATOR_STATUS", event);
    }
}
