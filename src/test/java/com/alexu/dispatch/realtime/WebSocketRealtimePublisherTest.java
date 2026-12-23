package com.alexu.dispatch.realtime;

import com.alexu.dispatch.auth.AuthenticatedUser;
import com.alexu.dispatch.auth.Role;
import com.alexu.dispatch.websockets.WebSocketRealtimePublisher;
import com.alexu.dispatch.websockets.WebSocketSessionRegistry;
import com.alexu.dispatch.websockets.event.AssignmentCreatedEvent;
import com.alexu.dispatch.websockets.event.OperatorLocationEvent;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class WebSocketRealtimePublisherTest {

    private WebSocketSessionRegistry registry;
    private ObjectMapper objectMapper;
    private WebSocketRealtimePublisher publisher;

    @BeforeEach
    void setUp() {
        registry = new WebSocketSessionRegistry();
        objectMapper = new ObjectMapper().findAndRegisterModules();
        publisher = new WebSocketRealtimePublisher(registry, objectMapper);
    }

    @Test
    void pushToOperatorSendsValidJsonWithTypePayloadAndTimestamp() throws Exception {
        AuthenticatedUser operator = new AuthenticatedUser(42L, "op42@ops.alexu.edu.eg", Role.OPERATOR);
        WebSocketSession session = mock(WebSocketSession.class);
        when(session.isOpen()).thenReturn(true);
        registry.register(operator, session);

        AssignmentCreatedEvent payload = new AssignmentCreatedEvent(
                10L, 42L, 1001L, 31.2001, 29.9187, 5, "Cardiac arrest"
        );

        publisher.pushToOperator(42L, "ASSIGNMENT_CREATED", payload);

        ArgumentCaptor<TextMessage> captor = ArgumentCaptor.forClass(TextMessage.class);
        verify(session, times(1)).sendMessage(captor.capture());

        JsonNode root = objectMapper.readTree(captor.getValue().getPayload());
        assertThat(root.get("type").asText()).isEqualTo("ASSIGNMENT_CREATED");
        assertThat(root.hasNonNull("timestamp")).isTrue();
        assertThat(root.hasNonNull("payload")).isTrue();
        assertThat(root.get("payload").get("incidentId").asLong()).isEqualTo(10L);
        assertThat(root.get("payload").get("operatorUserId").asLong()).isEqualTo(42L);
        assertThat(root.get("payload").get("description").asText()).isEqualTo("Cardiac arrest");
    }

    @Test
    void broadcastToAdminsSendsToAllConnectedAdminsAndNoOpsWhenNoneConnected() throws Exception {
        OperatorLocationEvent payload = new OperatorLocationEvent(42L, 31.2001, 29.9187, "AVAILABLE");

        // No connected admins -> safely does nothing
        assertThat(registry.hasConnectedAdmins()).isFalse();
        publisher.broadcastToAdmins("OPERATOR_LOCATION", payload);

        AuthenticatedUser admin1 = new AuthenticatedUser(1L, "admin1@alexu.edu.eg", Role.ADMIN);
        AuthenticatedUser admin2 = new AuthenticatedUser(2L, "admin2@alexu.edu.eg", Role.ADMIN);
        WebSocketSession adminSession1 = mock(WebSocketSession.class);
        WebSocketSession adminSession2 = mock(WebSocketSession.class);
        when(adminSession1.isOpen()).thenReturn(true);
        when(adminSession2.isOpen()).thenReturn(true);

        registry.register(admin1, adminSession1);
        registry.register(admin2, adminSession2);

        publisher.broadcastToAdmins("OPERATOR_LOCATION", payload);

        ArgumentCaptor<TextMessage> captor1 = ArgumentCaptor.forClass(TextMessage.class);
        ArgumentCaptor<TextMessage> captor2 = ArgumentCaptor.forClass(TextMessage.class);
        verify(adminSession1, times(1)).sendMessage(captor1.capture());
        verify(adminSession2, times(1)).sendMessage(captor2.capture());

        JsonNode root1 = objectMapper.readTree(captor1.getValue().getPayload());
        JsonNode root2 = objectMapper.readTree(captor2.getValue().getPayload());
        assertThat(root1.get("type").asText()).isEqualTo("OPERATOR_LOCATION");
        assertThat(root2.get("type").asText()).isEqualTo("OPERATOR_LOCATION");
        assertThat(root1.get("payload").get("operatorUserId").asLong()).isEqualTo(42L);
        assertThat(root2.get("payload").get("operatorUserId").asLong()).isEqualTo(42L);
    }

    @Test
    void sendingToClosedSessionSafelyDoesNothing() throws Exception {
        AuthenticatedUser operator = new AuthenticatedUser(42L, "op42@ops.alexu.edu.eg", Role.OPERATOR);
        WebSocketSession closedSession = mock(WebSocketSession.class);
        when(closedSession.isOpen()).thenReturn(false);
        registry.register(operator, closedSession);

        AssignmentCreatedEvent payload = new AssignmentCreatedEvent(
                11L, 42L, 1001L, 31.2001, 29.9187, 4, "Traffic collision"
        );

        publisher.pushToOperator(42L, "ASSIGNMENT_CREATED", payload);

        verify(closedSession, never()).sendMessage(any());
    }
}
