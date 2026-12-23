package com.alexu.dispatch;

import com.alexu.dispatch.auth.AuthenticatedUser;
import com.alexu.dispatch.auth.JwtService;
import com.alexu.dispatch.auth.Role;
import com.alexu.dispatch.config.DispatchProperties;
import com.alexu.dispatch.dto.AdminDtos;
import com.alexu.dispatch.repository.AssignmentRepository;
import com.alexu.dispatch.repository.IncidentRepository;
import com.alexu.dispatch.service.AssignmentListener;
import com.alexu.dispatch.service.AssignmentService;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DispatchUnitTests {

    @Test
    void jwtRoundTripPreservesUserIdEmailAndRole() {
        DispatchProperties props = new DispatchProperties();
        JwtService jwtService = new JwtService(props);

        String token = jwtService.generateToken(42L, "unit42@ops.alexu.edu.eg", Role.OPERATOR);
        AuthenticatedUser parsed = jwtService.parseToken(token).orElseThrow();

        assertThat(parsed.userId()).isEqualTo(42L);
        assertThat(parsed.email()).isEqualTo("unit42@ops.alexu.edu.eg");
        assertThat(parsed.role()).isEqualTo(Role.OPERATOR);
    }

    @Test
    void wktFormattingUsesMysqlSrid4326LatLonOrder() {
        String wkt = IncidentRepository.toWktPoint(31.2001, 29.9187);
        assertThat(wkt).isEqualTo("POINT(31.200100 29.918700)");
    }

    @Test
    void assignmentServiceRetriesOnMysqlDeadlockAndNotifiesListener() {
        AssignmentRepository repo = mock(AssignmentRepository.class);
        DispatchProperties props = new DispatchProperties();
        props.getAssignment().getRetry().setMaxAttempts(4);
        props.getAssignment().getRetry().setInitialBackoffMs(1);
        props.getAssignment().getRetry().setMaxBackoffMs(5);

        AtomicInteger calls = new AtomicInteger();
        when(repo.callDispatchNextIncident()).thenAnswer(inv -> {
            if (calls.incrementAndGet() < 3) {
                SQLException deadlock = new SQLException("Deadlock found", "40001", 1213);
                throw new CannotAcquireLockException("deadlock", deadlock);
            }
            return AdminDtos.DispatchAttemptResult.assigned(99L, 10L, 101L);
        });

        List<AssignmentListener.AssignmentEvent> events = new ArrayList<>();
        AssignmentListener listener = new AssignmentListener() {
            @Override
            public void onIncidentAssigned(AssignmentEvent event) {
                events.add(event);
            }
        };

        IncidentRepository incidentRepo = mock(IncidentRepository.class);
        ApplicationEventPublisher eventPublisher = mock(ApplicationEventPublisher.class);
        AssignmentService service = new AssignmentService(repo, incidentRepo, props, List.of(listener), eventPublisher);
        AdminDtos.DispatchAttemptResult result = service.assignNext();

        assertThat(result.assigned()).isTrue();
        assertThat(result.assignmentId()).isEqualTo(99L);
        assertThat(events).hasSize(1);
        assertThat(events.get(0).operatorId()).isEqualTo(101L);
        verify(repo, times(3)).callDispatchNextIncident();
    }

    @Test
    void assignmentBatchStopsAtMaxBatchSizeGuard() {
        AssignmentRepository repo = mock(AssignmentRepository.class);
        DispatchProperties props = new DispatchProperties();
        props.getAssignment().setMaxBatchSize(3);

        when(repo.callDispatchNextIncident()).thenReturn(
                AdminDtos.DispatchAttemptResult.assigned(1L, 1L, 101L),
                AdminDtos.DispatchAttemptResult.assigned(2L, 2L, 102L),
                AdminDtos.DispatchAttemptResult.assigned(3L, 3L, 103L),
                AdminDtos.DispatchAttemptResult.assigned(4L, 4L, 104L)
        );

        IncidentRepository incidentRepo = mock(IncidentRepository.class);
        ApplicationEventPublisher eventPublisher = mock(ApplicationEventPublisher.class);
        AssignmentService service = new AssignmentService(repo, incidentRepo, props, List.of(), eventPublisher);
        List<AdminDtos.DispatchAttemptResult> matches = service.assignUntilExhausted();

        assertThat(matches).hasSize(3);
        verify(repo, times(3)).callDispatchNextIncident();
    }

    @Test
    void bcryptEncoderMatchesSeedAdminHashFromMigration05() {
        BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(10);
        String migrationHash = "$2a$10$tNnQQc5C4rDu/9/.WDKP8ubTsxwWb7IU9Qn3R05R/Y8L8rFuRAROG";
        assertThat(encoder.matches("Admin@1234", migrationHash)).isTrue();
        assertThat(encoder.matches("WrongPassword", migrationHash)).isFalse();
    }
}
