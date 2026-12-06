package com.app.notificationservice.notification.infrastructure.events;

import java.time.Instant;
import java.util.UUID;

import lombok.Builder;

import com.app.notificationservice.shared.infrastructure.events.EventMessage;

/**
 * Mirror of post-command-service's CollabJoinRequestCreatedEvent (rk.post.collab.request.created); the enums are
 * kept as their names.
 */
@Builder
public record CollabJoinRequestCreatedEvent(
        UUID id,
        UUID correlationId,
        Instant occurredAt,
        UUID collabId,
        UUID userId,
        String status,
        String role,
        Instant createdAt
) implements EventMessage {
}
