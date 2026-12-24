package com.alexu.dispatch.websockets;

import com.alexu.dispatch.auth.AuthenticatedUser;
import com.alexu.dispatch.auth.JwtHandshakeInterceptor;
import com.alexu.dispatch.websockets.WebSocketSessionRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

@Slf4j
@Component
public class DispatchWebSocketHandler extends TextWebSocketHandler {

    private final WebSocketSessionRegistry sessionRegistry;

    public DispatchWebSocketHandler(WebSocketSessionRegistry sessionRegistry) {
        this.sessionRegistry = sessionRegistry;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws Exception {
        AuthenticatedUser user = extractUser(session);
        if (user == null) {
            session.close(CloseStatus.POLICY_VIOLATION);
            return;
        }
        sessionRegistry.register(user, session);
        log.debug("WS connected: userId={}, role={}, sessionId={}", user.userId(), user.role(), session.getId());
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) throws Exception {
        // Optional keep-alive heartbeat; all real actions go through Phase 1 REST APIs
        if ("ping".equalsIgnoreCase(message.getPayload().trim())) {
            synchronized (session) {
                if (session.isOpen()) {
                    session.sendMessage(new TextMessage("pong"));
                }
            }
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        AuthenticatedUser user = extractUser(session);
        if (user != null) {
            sessionRegistry.unregister(user, session);
            log.debug("WS closed: userId={}, role={}, status={}", user.userId(), user.role(), status);
        }
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) throws Exception {
        AuthenticatedUser user = extractUser(session);
        if (user != null) {
            sessionRegistry.unregister(user, session);
        }
        if (session.isOpen()) {
            session.close(CloseStatus.SERVER_ERROR);
        }
        log.warn("WS transport error on sessionId={}: {}", session.getId(), exception.getMessage());
    }

    private AuthenticatedUser extractUser(WebSocketSession session) {
        Object attr = session.getAttributes().get(JwtHandshakeInterceptor.ATTR_USER);
        return (attr instanceof AuthenticatedUser user) ? user : null;
    }
}
