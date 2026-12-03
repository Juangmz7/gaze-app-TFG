package com.app.notificationservice.notification.infrastructure.events;

import java.time.Instant;
import java.util.UUID;

import lombok.Builder;

import com.app.notificationservice.shared.infrastructure.events.EventMessage;

/** Mirror of post-command-service's CollabDeletedEvent (rk.post.collab.deleted). */
@Builder
public record CollabDeletedEvent(
        UUID id,
        UUID correlationId,
        UUID collabId,
        UUID actionedBy,
        Instant occurredAt
) implements EventMessage {
}
