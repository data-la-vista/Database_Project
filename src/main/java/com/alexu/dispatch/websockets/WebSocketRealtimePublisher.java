package com.alexu.dispatch.websockets;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import java.io.IOException;
import java.util.Optional;

@Slf4j
@Service
public class WebSocketRealtimePublisher implements RealtimePublisher {
    private final WebSocketSessionRegistry sessionRegistry;
    private final ObjectMapper objectMapper;

    public WebSocketRealtimePublisher(
            WebSocketSessionRegistry sessionRegistry,
            ObjectMapper objectMapper
    ) {
        this.sessionRegistry = sessionRegistry;
        this.objectMapper = objectMapper;
    }

    @Override
    public void pushToOperator(long operatorUserId, String eventType, Object payload) {
        Optional<WebSocketSession> sessionOpt = sessionRegistry.getOperatorSession(operatorUserId);
        if (sessionOpt.isEmpty()) {
            return;
        }
        TextMessage message = toTextMessage(eventType, payload);
        send(sessionOpt.get(), message);
    }

    @Override
    public void pushToCitizen(long citizenUserId, String eventType, Object payload) {
        Optional<WebSocketSession> sessionOpt = sessionRegistry.getCitizenSession(citizenUserId);
        if (sessionOpt.isEmpty()) {
            return;
        }
        TextMessage message = toTextMessage(eventType, payload);
        send(sessionOpt.get(), message);
    }

    @Override
    public void broadcastToAdmins(String eventType, Object payload) {
        if (!sessionRegistry.hasConnectedAdmins()) {
            return;
        }
        TextMessage message = toTextMessage(eventType, payload);
        if (message == null) {
            return;
        }
        for (WebSocketSession adminSession : sessionRegistry.getAdminSessions()) {
            send(adminSession, message);
        }
    }

    private TextMessage toTextMessage(String eventType, Object payload) {
        try {
            String json = objectMapper.writeValueAsString(WsMessage.of(eventType, payload));
            return new TextMessage(json);
        } catch (JsonProcessingException ex) {
            log.error("Failed to serialize WS message type={}: {}", eventType, ex.getMessage());
            return null;
        }
    }

    private void send(WebSocketSession session, TextMessage message) {
        if (message == null || !session.isOpen()) {
            return;
        }
        synchronized (session) {
            if (!session.isOpen()) {
                return;
            }
            try {
                session.sendMessage(message);
            } catch (IOException ex) {
                log.warn("Failed to send WS message to sessionId={}: {}", session.getId(), ex.getMessage());
            }
        }
    }
}
