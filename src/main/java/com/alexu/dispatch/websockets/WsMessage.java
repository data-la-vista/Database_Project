package com.alexu.dispatch.websockets;

import java.time.Instant;

public record WsMessage<T>(
        String type,
        T payload,
        Instant timestamp
) {
    public static <T> WsMessage<T> of(String type, T payload) {
        return new WsMessage<>(type, payload, Instant.now());
    }
}
