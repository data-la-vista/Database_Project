package com.alexu.dispatch.realtime;

import com.alexu.dispatch.auth.JwtService;
import com.alexu.dispatch.auth.Role;
import com.alexu.dispatch.repository.AssignmentRepository;
import com.alexu.dispatch.repository.IncidentRepository;
import com.alexu.dispatch.repository.OperatorRepository;
import com.alexu.dispatch.repository.StatsRepository;
import com.alexu.dispatch.repository.UserRepository;
import com.alexu.dispatch.websockets.WebSocketSessionRegistry;
import com.alexu.dispatch.websockets.event.AssignmentCreatedEvent;
import com.alexu.dispatch.websockets.event.IncidentUpdatedEvent;
import com.alexu.dispatch.websockets.event.OperatorLocationEvent;
import com.alexu.dispatch.websockets.event.OperatorStatusEvent;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "spring.autoconfigure.exclude=org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration,org.springframework.boot.autoconfigure.jdbc.JdbcTemplateAutoConfiguration"
        }
)
class DispatchWebSocketIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private ApplicationEventPublisher eventPublisher;

    @Autowired
    private WebSocketSessionRegistry sessionRegistry;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private AssignmentRepository assignmentRepository;

    @MockitoBean
    private IncidentRepository incidentRepository;

    @MockitoBean
    private OperatorRepository operatorRepository;

    @MockitoBean
    private StatsRepository statsRepository;

    @MockitoBean
    private UserRepository userRepository;

    private static final class RecordingTextWebSocketHandler extends TextWebSocketHandler {

        private final BlockingQueue<String> messages = new LinkedBlockingQueue<>();

        @Override
        protected void handleTextMessage(WebSocketSession session, TextMessage message) {
            messages.add(message.getPayload());
        }

        String pollMessage(long timeout, TimeUnit unit) throws InterruptedException {
            return messages.poll(timeout, unit);
        }
    }

    private String wsUrl(String token) {
        return "ws://localhost:" + port + "/ws?token=" + token;
    }

    @Test
    void invalidTokenConnectionIsRejected() {
        StandardWebSocketClient client = new StandardWebSocketClient();
        RecordingTextWebSocketHandler handler = new RecordingTextWebSocketHandler();

        try {
            WebSocketSession session = client.execute(handler, wsUrl("invalid.jwt.token"))
                    .get(5, TimeUnit.SECONDS);
            session.close();
            fail("Expected WebSocket handshake with invalid token to be rejected");
        } catch (ExecutionException expected) {
            assertThat(expected.getCause()).isNotNull();
        } catch (Exception ex) {
            fail("Unexpected exception type: " + ex.getClass().getName() + " - " + ex.getMessage());
        }
    }

    @Test
    void pingReceivesPongAndDomainEventsRouteToAuthorizedRoles() throws Exception {
        long operatorUserId = 42L;
        long citizenUserId = 1001L;
        long adminUserId = 1L;

        String operatorToken = jwtService.generateToken(operatorUserId, "op42@ops.alexu.edu.eg", Role.OPERATOR);
        String citizenToken = jwtService.generateToken(citizenUserId, "citizen@example.com", Role.CITIZEN);
        String adminToken = jwtService.generateToken(adminUserId, "admin@alexu.edu.eg", Role.ADMIN);

        StandardWebSocketClient client = new StandardWebSocketClient();
        RecordingTextWebSocketHandler operatorHandler = new RecordingTextWebSocketHandler();
        RecordingTextWebSocketHandler citizenHandler = new RecordingTextWebSocketHandler();
        RecordingTextWebSocketHandler adminHandler = new RecordingTextWebSocketHandler();

        WebSocketSession operatorSession = null;
        WebSocketSession citizenSession = null;
        WebSocketSession adminSession = null;

        try {
            operatorSession = client.execute(operatorHandler, wsUrl(operatorToken)).get(5, TimeUnit.SECONDS);
            citizenSession = client.execute(citizenHandler, wsUrl(citizenToken)).get(5, TimeUnit.SECONDS);
            adminSession = client.execute(adminHandler, wsUrl(adminToken)).get(5, TimeUnit.SECONDS);

            // Wait until server registers all 3 sessions in WebSocketSessionRegistry
            waitForSessionRegistration(operatorUserId, citizenUserId);

            // 1. Verify ping -> pong heartbeat
            operatorSession.sendMessage(new TextMessage("ping"));
            String pong = operatorHandler.pollMessage(3, TimeUnit.SECONDS);
            assertThat(pong).isEqualTo("pong");

            // 2. Publish all 4 domain events
            eventPublisher.publishEvent(new AssignmentCreatedEvent(
                    501L, operatorUserId, citizenUserId, 31.2001, 29.9187, 5, "Building fire"
            ));
            eventPublisher.publishEvent(new IncidentUpdatedEvent(
                    501L, citizenUserId, operatorUserId, "ARRIVED", 31.2001, 29.9187, 5
            ));
            eventPublisher.publishEvent(new OperatorLocationEvent(
                    operatorUserId, 31.2055, 29.9210, "BUSY"
            ));
            eventPublisher.publishEvent(new OperatorStatusEvent(
                    operatorUserId, true, "BUSY"
            ));

            // 3. Verify Operator receives ASSIGNMENT_CREATED and does NOT receive OPERATOR_LOCATION
            String opMsgRaw = operatorHandler.pollMessage(3, TimeUnit.SECONDS);
            assertThat(opMsgRaw).isNotNull();
            JsonNode opMsg = objectMapper.readTree(opMsgRaw);
            assertThat(opMsg.get("type").asText()).isEqualTo("ASSIGNMENT_CREATED");
            assertThat(opMsg.get("payload").get("incidentId").asLong()).isEqualTo(501L);
            assertThat(opMsg.get("payload").get("operatorUserId").asLong()).isEqualTo(operatorUserId);
            assertThat(opMsg.get("payload").get("description").asText()).isEqualTo("Building fire");

            String opExtra = operatorHandler.pollMessage(300, TimeUnit.MILLISECONDS);
            assertThat(opExtra).isNull();

            // 4. Verify Citizen receives INCIDENT_UPDATED (from assignment + from status update) and NOT OPERATOR_LOCATION
            String citizenMsg1Raw = citizenHandler.pollMessage(3, TimeUnit.SECONDS);
            String citizenMsg2Raw = citizenHandler.pollMessage(3, TimeUnit.SECONDS);
            assertThat(citizenMsg1Raw).isNotNull();
            assertThat(citizenMsg2Raw).isNotNull();

            JsonNode citizenMsg1 = objectMapper.readTree(citizenMsg1Raw);
            JsonNode citizenMsg2 = objectMapper.readTree(citizenMsg2Raw);
            assertThat(citizenMsg1.get("type").asText()).isEqualTo("INCIDENT_UPDATED");
            assertThat(citizenMsg2.get("type").asText()).isEqualTo("INCIDENT_UPDATED");
            assertThat(citizenMsg2.get("payload").get("status").asText()).isEqualTo("ARRIVED");

            String citizenExtra = citizenHandler.pollMessage(300, TimeUnit.MILLISECONDS);
            assertThat(citizenExtra).isNull();

            // 5. Verify Admin receives all 4 events with matching JSON fields
            List<JsonNode> adminMessages = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                String raw = adminHandler.pollMessage(3, TimeUnit.SECONDS);
                assertThat(raw).as("Admin message #" + (i + 1)).isNotNull();
                adminMessages.add(objectMapper.readTree(raw));
            }

            JsonNode adminAssign = findByType(adminMessages, "ASSIGNMENT_CREATED");
            JsonNode adminIncident = findByType(adminMessages, "INCIDENT_UPDATED");
            JsonNode adminLocation = findByType(adminMessages, "OPERATOR_LOCATION");
            JsonNode adminStatus = findByType(adminMessages, "OPERATOR_STATUS");

            assertThat(adminAssign).isNotNull();
            assertThat(adminAssign.get("payload").get("incidentId").asLong()).isEqualTo(501L);
            assertThat(adminAssign.get("payload").get("operatorUserId").asLong()).isEqualTo(operatorUserId);
            assertThat(adminAssign.get("payload").get("citizenUserId").asLong()).isEqualTo(citizenUserId);
            assertThat(adminAssign.get("payload").get("severity").asInt()).isEqualTo(5);

            assertThat(adminIncident).isNotNull();
            assertThat(adminIncident.get("payload").get("incidentId").asLong()).isEqualTo(501L);
            assertThat(adminIncident.get("payload").get("status").asText()).isEqualTo("ARRIVED");

            assertThat(adminLocation).isNotNull();
            assertThat(adminLocation.get("payload").get("operatorUserId").asLong()).isEqualTo(operatorUserId);
            assertThat(adminLocation.get("payload").get("lat").asDouble()).isEqualTo(31.2055);
            assertThat(adminLocation.get("payload").get("lng").asDouble()).isEqualTo(29.9210);
            assertThat(adminLocation.get("payload").get("status").asText()).isEqualTo("BUSY");

            assertThat(adminStatus).isNotNull();
            assertThat(adminStatus.get("payload").get("operatorUserId").asLong()).isEqualTo(operatorUserId);
            assertThat(adminStatus.get("payload").get("onDuty").asBoolean()).isTrue();
            assertThat(adminStatus.get("payload").get("status").asText()).isEqualTo("BUSY");
        } finally {
            closeQuietly(operatorSession);
            closeQuietly(citizenSession);
            closeQuietly(adminSession);
        }
    }

    private void waitForSessionRegistration(long operatorUserId, long citizenUserId) throws InterruptedException {
        for (int attempt = 0; attempt < 40; attempt++) {
            boolean opReady = sessionRegistry.getOperatorSession(operatorUserId).isPresent();
            boolean citizenReady = sessionRegistry.getCitizenSession(citizenUserId).isPresent();
            boolean adminReady = sessionRegistry.hasConnectedAdmins();
            if (opReady && citizenReady && adminReady) {
                return;
            }
            Thread.sleep(50);
        }
        fail("Timed out waiting for WebSocket sessions to register in WebSocketSessionRegistry");
    }

    private JsonNode findByType(List<JsonNode> messages, String type) {
        for (JsonNode node : messages) {
            if (node.has("type") && type.equals(node.get("type").asText())) {
                return node;
            }
        }
        return null;
    }

    private void closeQuietly(WebSocketSession session) {
        if (session != null && session.isOpen()) {
            try {
                session.close();
            } catch (Exception ignored) {
                // ignore close errors during cleanup
            }
        }
    }
}
