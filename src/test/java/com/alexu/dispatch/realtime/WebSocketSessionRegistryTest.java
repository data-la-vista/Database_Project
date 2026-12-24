package com.alexu.dispatch.realtime;

import com.alexu.dispatch.auth.AuthenticatedUser;
import com.alexu.dispatch.auth.Role;
import com.alexu.dispatch.websockets.WebSocketSessionRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.WebSocketSession;

import java.util.Collection;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class WebSocketSessionRegistryTest {

    private WebSocketSessionRegistry registry;

    @BeforeEach
    void setUp() {
        registry = new WebSocketSessionRegistry();
    }

    @Test
    void registerAndLookupForOperatorCitizenAndAdmin() {
        AuthenticatedUser operator = new AuthenticatedUser(42L, "op42@ops.alexu.edu.eg", Role.OPERATOR);
        AuthenticatedUser citizen = new AuthenticatedUser(1001L, "citizen@example.com", Role.CITIZEN);
        AuthenticatedUser admin1 = new AuthenticatedUser(1L, "admin1@alexu.edu.eg", Role.ADMIN);
        AuthenticatedUser admin2 = new AuthenticatedUser(2L, "admin2@alexu.edu.eg", Role.ADMIN);

        WebSocketSession opSession = mock(WebSocketSession.class);
        WebSocketSession citizenSession = mock(WebSocketSession.class);
        WebSocketSession adminSession1 = mock(WebSocketSession.class);
        WebSocketSession adminSession2 = mock(WebSocketSession.class);

        assertThat(registry.hasConnectedAdmins()).isFalse();

        registry.register(operator, opSession);
        registry.register(citizen, citizenSession);
        registry.register(admin1, adminSession1);
        registry.register(admin2, adminSession2);

        Optional<WebSocketSession> foundOp = registry.getOperatorSession(42L);
        Optional<WebSocketSession> foundCitizen = registry.getCitizenSession(1001L);
        Collection<WebSocketSession> adminSessions = registry.getAdminSessions();

        assertThat(foundOp).isPresent();
        assertThat(foundOp.get()).isSameAs(opSession);

        assertThat(foundCitizen).isPresent();
        assertThat(foundCitizen.get()).isSameAs(citizenSession);

        assertThat(registry.hasConnectedAdmins()).isTrue();
        assertThat(adminSessions).containsExactlyInAnyOrder(adminSession1, adminSession2);

        registry.unregister(operator, opSession);
        registry.unregister(citizen, citizenSession);
        registry.unregister(admin1, adminSession1);
        registry.unregister(admin2, adminSession2);

        assertThat(registry.getOperatorSession(42L)).isEmpty();
        assertThat(registry.getCitizenSession(1001L)).isEmpty();
        assertThat(registry.hasConnectedAdmins()).isFalse();
        assertThat(registry.getAdminSessions()).isEmpty();
    }

    @Test
    void reconnectRaceConditionDoesNotRemoveNewOperatorSession() {
        AuthenticatedUser operator42 = new AuthenticatedUser(42L, "op42@ops.alexu.edu.eg", Role.OPERATOR);
        WebSocketSession sessionOld = mock(WebSocketSession.class);
        WebSocketSession sessionNew = mock(WebSocketSession.class);

        registry.register(operator42, sessionOld);
        registry.register(operator42, sessionNew);

        // Stale disconnect arrives after new session has already registered
        registry.unregister(operator42, sessionOld);

        Optional<WebSocketSession> current = registry.getOperatorSession(42L);
        assertThat(current).isPresent();
        assertThat(current.get()).isSameAs(sessionNew);
    }
}
