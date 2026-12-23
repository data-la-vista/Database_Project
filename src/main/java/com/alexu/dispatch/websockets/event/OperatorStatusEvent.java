package com.alexu.dispatch.websockets.event;

public record OperatorStatusEvent(
        long operatorUserId,
        boolean onDuty,
        String status
) {
}
