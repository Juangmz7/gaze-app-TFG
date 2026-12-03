package com.app.notificationservice.notification.infrastructure.events;

import java.time.Instant;
import java.util.UUID;

import lombok.Builder;

import com.app.notificationservice.shared.infrastructure.events.EventMessage;

/** Mirror of social-service's UserDeletedEvent (rk.user.deleted). */
@Builder
public record UserDeletedEvent(
        UUID id,
        UUID correlationId,
        Instant occurredAt,
        UUID userId
) implements EventMessage {
}
