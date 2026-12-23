package com.alexu.dispatch.websockets.event;

public record OperatorLocationEvent(
        long operatorUserId,
        double lat,
        double lng,
        String status
) {}
