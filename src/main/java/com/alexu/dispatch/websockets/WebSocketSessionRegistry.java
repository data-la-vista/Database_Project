package com.alexu.dispatch.websockets;

import com.alexu.dispatch.auth.AuthenticatedUser;
import org.springframework.stereotype.Service;
import org.springframework.web.socket.WebSocketSession;

import java.util.Collection;
import java.util.Collections;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class WebSocketSessionRegistry {

    private final ConcurrentHashMap<Long, WebSocketSession> operatorSessions = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, WebSocketSession> citizenSessions = new ConcurrentHashMap<>();
    private final Set<WebSocketSession> adminSessions = ConcurrentHashMap.newKeySet();

    public void register(AuthenticatedUser user, WebSocketSession session) {
        switch (user.role()) {
            case OPERATOR -> operatorSessions.put(user.userId(), session);
            case CITIZEN -> citizenSessions.put(user.userId(), session);
            case ADMIN -> adminSessions.add(session);
        }
    }

    public void unregister(AuthenticatedUser user, WebSocketSession session) {
        switch (user.role()) {
            case OPERATOR -> operatorSessions.remove(user.userId(), session);
            case CITIZEN -> citizenSessions.remove(user.userId(), session);
            case ADMIN -> adminSessions.remove(session);
        }
    }

    public Optional<WebSocketSession> getOperatorSession(long operatorUserId) {
        return Optional.ofNullable(operatorSessions.get(operatorUserId));
    }

    public Optional<WebSocketSession> getCitizenSession(long citizenUserId) {
        return Optional.ofNullable(citizenSessions.get(citizenUserId));
    }

    public Collection<WebSocketSession> getAdminSessions() {
        return Collections.unmodifiableSet(adminSessions);
    }
    public boolean hasConnectedAdmins() {
        return !adminSessions.isEmpty();
    }
}
