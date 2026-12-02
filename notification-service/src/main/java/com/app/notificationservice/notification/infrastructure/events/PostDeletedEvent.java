package com.app.notificationservice.notification.infrastructure.events;

import java.time.Instant;
import java.util.UUID;

import lombok.Builder;

import com.app.notificationservice.shared.infrastructure.events.EventMessage;

/** Mirror of post-command-service's PostDeletedEvent (rk.post.deleted). */
@Builder
public record PostDeletedEvent(
        UUID id,
        UUID correlationId,
        UUID postId,
        UUID userId,
        Instant occurredAt
) implements EventMessage {
}
