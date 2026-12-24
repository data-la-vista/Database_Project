package com.alexu.dispatch.service;

import com.alexu.dispatch.config.DispatchProperties;
import com.alexu.dispatch.dto.AdminDtos;
import com.alexu.dispatch.dto.IncidentDtos;
import com.alexu.dispatch.exception.GlobalExceptionHandler;
import com.alexu.dispatch.repository.AssignmentRepository;
import com.alexu.dispatch.repository.IncidentRepository;
import com.alexu.dispatch.websockets.event.AssignmentCreatedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Core assignment engine delegating transactional locking to MySQL's
 * sp_dispatch_next_incident() stored procedure (READ COMMITTED + FOR UPDATE SKIP LOCKED
 * + UNIQUE active_operator_id / active_incident_id).
 *
 * Intentionally NOT annotated with @Transactional so the stored procedure owns its
 * transaction lifecycle and isolation level.
 */
@Service
public class AssignmentService {

    private static final Logger log = LoggerFactory.getLogger(AssignmentService.class);
    private static final int MYSQL_ERR_DEADLOCK = 1213;
    private static final int MYSQL_ERR_LOCK_TIMEOUT = 1205;

    private final AssignmentRepository assignmentRepository;
    private final IncidentRepository incidentRepository;
    private final DispatchProperties properties;
    private final List<AssignmentListener> listeners;
    private final ApplicationEventPublisher eventPublisher;

    public AssignmentService(
            AssignmentRepository assignmentRepository,
            IncidentRepository incidentRepository,
            DispatchProperties properties,
            List<AssignmentListener> listeners,
            ApplicationEventPublisher eventPublisher
    ) {
        this.assignmentRepository = assignmentRepository;
        this.incidentRepository = incidentRepository;
        this.properties = properties;
        this.listeners = listeners;
        this.eventPublisher = eventPublisher;
    }

    /**
     * Performs a single atomic assignment attempt with bounded retry + jittered backoff
     * on MySQL deadlock (1213) or lock-wait timeout (1205).
     */
    public AdminDtos.DispatchAttemptResult assignNext() {
        DispatchProperties.Assignment.Retry retry = properties.getAssignment().getRetry();
        int maxAttempts = Math.max(1, retry.getMaxAttempts());
        long backoffMs = Math.max(1, retry.getInitialBackoffMs());
        long maxBackoffMs = Math.max(backoffMs, retry.getMaxBackoffMs());

        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                AdminDtos.DispatchAttemptResult result = assignmentRepository.callDispatchNextIncident();
                if (result.assigned() && result.assignmentId() != null
                        && result.incidentId() != null && result.operatorId() != null) {
                    notifyAssigned(result.assignmentId(), result.incidentId(), result.operatorId());
                    publishAssignmentCreated(result.incidentId(), result.operatorId());
                }
                return result;
            } catch (DataAccessException ex) {
                if (isRetryableLockError(ex) && attempt < maxAttempts) {
                    long jitter = ThreadLocalRandom.current().nextLong(0, backoffMs + 1);
                    long sleepMs = Math.min(maxBackoffMs, backoffMs + jitter);
                    log.warn("Transient MySQL lock contention during assignNext (attempt {}/{}), retrying in {} ms",
                            attempt, maxAttempts, sleepMs);
                    sleepQuietly(sleepMs);
                    backoffMs = Math.min(maxBackoffMs, backoffMs * 2);
                    continue;
                }
                throw ex;
            }
        }
        return AdminDtos.DispatchAttemptResult.none("RETRY_EXHAUSTED", null);
    }

    /**
     * Repeatedly runs assignNext() until no further (incident, operator) pair can be matched,
     * capped at dispatch.assignment.max-batch-size to prevent runaway loops.
     */
    public List<AdminDtos.DispatchAttemptResult> assignUntilExhausted() {
        int maxBatch = Math.max(1, properties.getAssignment().getMaxBatchSize());
        List<AdminDtos.DispatchAttemptResult> matches = new ArrayList<>();

        for (int i = 0; i < maxBatch; i++) {
            AdminDtos.DispatchAttemptResult res = assignNext();
            if (!res.assigned()) {
                break;
            }
            matches.add(res);
        }
        return matches;
    }

    private boolean isRetryableLockError(Throwable ex) {
        SQLException sqlEx = GlobalExceptionHandler.findSqlException(ex);
        if (sqlEx == null) {
            return false;
        }
        int code = sqlEx.getErrorCode();
        return code == MYSQL_ERR_DEADLOCK || code == MYSQL_ERR_LOCK_TIMEOUT;
    }

    private void sleepQuietly(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        }
    }

    private void notifyAssigned(long assignmentId, long incidentId, long operatorId) {
        var event = new AssignmentListener.AssignmentEvent(assignmentId, incidentId, operatorId, Instant.now());
        for (AssignmentListener listener : listeners) {
            try {
                listener.onIncidentAssigned(event);
            } catch (Exception ex) {
                log.error("AssignmentListener {} failed for assignmentId={}",
                        listener.getClass().getSimpleName(), assignmentId, ex);
            }
        }
    }

    private void publishAssignmentCreated(long incidentId, long operatorId) {
        Optional<IncidentDtos.IncidentResponse> incidentOpt =
                incidentRepository.findById(incidentId, properties.getPriority());
        if (incidentOpt.isPresent()) {
            IncidentDtos.IncidentResponse incident = incidentOpt.get();
            eventPublisher.publishEvent(new AssignmentCreatedEvent(
                    incident.incidentId(),
                    operatorId,
                    incident.citizenId(),
                    incident.latitude(),
                    incident.longitude(),
                    incident.severity(),
                    incident.description()
            ));
        }
    }
}
