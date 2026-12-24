package com.alexu.dispatch.websockets;
public interface RealtimePublisher {

    void pushToOperator(long operatorUserId, String eventType, Object payload);

    void pushToCitizen(long citizenUserId, String eventType, Object payload);

    void broadcastToAdmins(String eventType, Object payload);
}
