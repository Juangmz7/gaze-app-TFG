package com.app.notificationservice.shared.testutil;

import java.time.Instant;
import java.util.UUID;

import com.app.notificationservice.shared.infrastructure.events.EventMessage;

/** Test-only outbound event: the service has no real one until a task introduces it. */
public record TestOutboxEvent(
        UUID id,
        UUID correlationId,
        Instant occurredAt,
        String message
) implements EventMessage {
}
