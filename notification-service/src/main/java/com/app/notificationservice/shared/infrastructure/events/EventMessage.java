package com.app.notificationservice.shared.infrastructure.events;

import java.time.Instant;
import java.util.UUID;

public interface EventMessage {
    UUID id();
    UUID correlationId();
    Instant occurredAt();
}
