package com.alexu.dispatch.service;

import com.alexu.dispatch.config.DispatchProperties;
import com.alexu.dispatch.dto.IncidentDtos;
import com.alexu.dispatch.dto.OperatorDtos;
import com.alexu.dispatch.exception.BadRequestException;
import com.alexu.dispatch.exception.ConflictException;
import com.alexu.dispatch.exception.ForbiddenException;
import com.alexu.dispatch.exception.NotFoundException;
import com.alexu.dispatch.repository.AssignmentRepository;
import com.alexu.dispatch.repository.IncidentRepository;
import com.alexu.dispatch.repository.OperatorRepository;
import com.alexu.dispatch.websockets.event.IncidentUpdatedEvent;
import com.alexu.dispatch.websockets.event.OperatorLocationEvent;
import com.alexu.dispatch.websockets.event.OperatorStatusEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Service
public class OperatorService {

    private static final Logger log = LoggerFactory.getLogger(OperatorService.class);

    private final OperatorRepository operatorRepository;
    private final AssignmentRepository assignmentRepository;
    private final IncidentRepository incidentRepository;
    private final AssignmentService assignmentService;
    private final DispatchProperties properties;
    private final List<AssignmentListener> listeners;
    private final ApplicationEventPublisher eventPublisher;

    public OperatorService(
            OperatorRepository operatorRepository,
            AssignmentRepository assignmentRepository,
            IncidentRepository incidentRepository,
            AssignmentService assignmentService,
            DispatchProperties properties,
            List<AssignmentListener> listeners,
            ApplicationEventPublisher eventPublisher
    ) {
        this.operatorRepository = operatorRepository;
        this.assignmentRepository = assignmentRepository;
        this.incidentRepository = incidentRepository;
        this.assignmentService = assignmentService;
        this.properties = properties;
        this.listeners = listeners;
        this.eventPublisher = eventPublisher;
    }

    public OperatorDtos.DutyStatusResponse goOnDuty(long operatorId, OperatorDtos.DutyOnRequest req) {
        Optional<String> currentStatusOpt = operatorRepository.findStatusById(operatorId);
        if (currentStatusOpt.isEmpty()) {
            throw new NotFoundException("Operator " + operatorId + " not found.");
        }
        String currentStatus = currentStatusOpt.get();

        if ("BUSY".equals(currentStatus)) {
            throw new ConflictException("Operator is currently BUSY on an active assignment.");
        }

        boolean locationUpdated = false;
        if (req != null && (req.latitude() != null || req.longitude() != null)) {
            if (req.latitude() == null || req.longitude() == null) {
                throw new BadRequestException("Both latitude and longitude must be provided together.");
            }
            operatorRepository.upsertLocation(operatorId, req.latitude(), req.longitude());
            locationUpdated = true;
        }

        operatorRepository.updateStatus(operatorId, "AVAILABLE");

        // Trigger dispatch so any waiting PENDING incident can be picked up immediately
        int assigned = assignmentService.assignUntilExhausted().size();

        String updatedStatus = operatorRepository.findStatusById(operatorId).orElse("AVAILABLE");
        eventPublisher.publishEvent(new OperatorStatusEvent(operatorId, true, updatedStatus));
        if (locationUpdated) {
            eventPublisher.publishEvent(new OperatorLocationEvent(
                    operatorId,
                    req.latitude(),
                    req.longitude(),
                    updatedStatus
            ));
        }

        return new OperatorDtos.DutyStatusResponse(operatorId, updatedStatus, assigned);
    }

    /**
     * Marks operator OFF_DUTY.
     * Cannot go off duty while holding an active mission — enforced in the database by the
     * `illegal_status_update_for_operator` BEFORE UPDATE trigger (which raises SQLSTATE 45000,
     * mapped to HTTP 409 Conflict).
     */
    public OperatorDtos.DutyStatusResponse goOffDuty(long operatorId) {
        int updated = operatorRepository.updateStatus(operatorId, "OFF_DUTY");
        if (updated == 0) {
            throw new NotFoundException("Operator " + operatorId + " not found.");
        }
        eventPublisher.publishEvent(new OperatorStatusEvent(operatorId, false, "OFF_DUTY"));
        return new OperatorDtos.DutyStatusResponse(operatorId, "OFF_DUTY", 0);
    }

    /**
     * High-frequency GPS location update: single parameterized UPSERT, zero extra reads.
     */
    public OperatorDtos.LocationUpdateResponse updateLocation(long operatorId, OperatorDtos.LocationUpdateRequest req) {
        operatorRepository.upsertLocation(operatorId, req.latitude(), req.longitude());
        Optional<String> statusOpt = operatorRepository.findStatusById(operatorId);
        String status = statusOpt.isPresent() ? statusOpt.get() : null;
        eventPublisher.publishEvent(new OperatorLocationEvent(
                operatorId,
                req.latitude(),
                req.longitude(),
                status
        ));
        return new OperatorDtos.LocationUpdateResponse(operatorId, req.latitude(), req.longitude(), "Location updated");
    }

    public OperatorDtos.ActiveAssignmentResponse getCurrentAssignment(long operatorId) {
        return assignmentRepository.findActiveByOperatorId(operatorId, properties.getPriority())
                .orElseThrow(() -> new NotFoundException("No active assignment for operator " + operatorId + "."));
    }

    public OperatorDtos.AssignmentActionResponse markArrived(long assignmentId, long operatorId) {
        Optional<AssignmentRepository.AssignmentLifecycleRow> rowOpt =
                assignmentRepository.findForLifecycleAction(assignmentId);
        if (rowOpt.isEmpty()) {
            throw new NotFoundException("Assignment " + assignmentId + " not found.");
        }
        AssignmentRepository.AssignmentLifecycleRow row = rowOpt.get();

        if (row.operatorId() != operatorId) {
            throw new ForbiddenException("Assignment " + assignmentId + " does not belong to this operator.");
        }
        if (row.activeIncidentId() == null || !"ASSIGNED".equals(row.incidentStatus())) {
            throw new ConflictException(
                    "Cannot mark ARRIVED: incident must be in ASSIGNED state (current: " + row.incidentStatus() + ").");
        }

        // Database triggers enforce ASSIGNED -> ARRIVED and set incident_assignment.arrived_at = NOW()
        incidentRepository.updateStatus(row.incidentId(), "ARRIVED");
        notifyArrived(row.assignmentId(), row.incidentId(), operatorId);
        publishIncidentUpdated(row.incidentId(), operatorId, "ARRIVED");

        return new OperatorDtos.AssignmentActionResponse(
                row.assignmentId(),
                row.incidentId(),
                operatorId,
                "ARRIVED",
                "BUSY",
                0
        );
    }

    public OperatorDtos.AssignmentActionResponse markResolved(long assignmentId, long operatorId) {
        Optional<AssignmentRepository.AssignmentLifecycleRow> rowOpt =
                assignmentRepository.findForLifecycleAction(assignmentId);
        if (rowOpt.isEmpty()) {
            throw new NotFoundException("Assignment " + assignmentId + " not found.");
        }
        AssignmentRepository.AssignmentLifecycleRow row = rowOpt.get();

        if (row.operatorId() != operatorId) {
            throw new ForbiddenException("Assignment " + assignmentId + " does not belong to this operator.");
        }
        if (row.activeIncidentId() == null || !"ARRIVED".equals(row.incidentStatus())) {
            throw new ConflictException(
                    "Cannot mark RESOLVED: incident must be in ARRIVED state (current: " + row.incidentStatus() + ").");
        }

        // Database triggers enforce ARRIVED -> RESOLVED, set resolved_at = NOW(),
        // clear active_incident_id/active_operator_id = NULL, and free operator -> AVAILABLE.
        incidentRepository.updateStatus(row.incidentId(), "RESOLVED");
        notifyResolved(row.assignmentId(), row.incidentId(), operatorId);
        publishIncidentUpdated(row.incidentId(), operatorId, "RESOLVED");

        // Immediately attempt to assign waiting incidents to the newly freed operator
        int nextAssigned = assignmentService.assignUntilExhausted().size();
        String opStatus = operatorRepository.findStatusById(operatorId).orElse("AVAILABLE");
        eventPublisher.publishEvent(new OperatorStatusEvent(
                operatorId,
                !"OFF_DUTY".equals(opStatus),
                opStatus
        ));

        return new OperatorDtos.AssignmentActionResponse(
                row.assignmentId(),
                row.incidentId(),
                operatorId,
                "RESOLVED",
                opStatus,
                nextAssigned
        );
    }

    private void publishIncidentUpdated(long incidentId, Long operatorUserId, String status) {
        Optional<IncidentDtos.IncidentResponse> incidentOpt =
                incidentRepository.findById(incidentId, properties.getPriority());
        if (incidentOpt.isPresent()) {
            IncidentDtos.IncidentResponse incident = incidentOpt.get();
            eventPublisher.publishEvent(new IncidentUpdatedEvent(
                    incident.incidentId(),
                    incident.citizenId(),
                    operatorUserId,
                    status,
                    incident.latitude(),
                    incident.longitude(),
                    incident.severity()
            ));
        }
    }

    private void notifyArrived(long assignmentId, long incidentId, long operatorId) {
        var event = new AssignmentListener.AssignmentEvent(assignmentId, incidentId, operatorId, Instant.now());
        for (AssignmentListener listener : listeners) {
            try {
                listener.onAssignmentArrived(event);
            } catch (Exception ex) {
                log.error("AssignmentListener {} failed on arrive", listener.getClass().getSimpleName(), ex);
            }
        }
    }

    private void notifyResolved(long assignmentId, long incidentId, long operatorId) {
        var event = new AssignmentListener.AssignmentEvent(assignmentId, incidentId, operatorId, Instant.now());
        for (AssignmentListener listener : listeners) {
            try {
                listener.onAssignmentResolved(event);
            } catch (Exception ex) {
                log.error("AssignmentListener {} failed on resolve", listener.getClass().getSimpleName(), ex);
            }
        }
    }
}
