package com.app.notificationservice.notification.infrastructure.events;

import java.time.Instant;
import java.util.UUID;

import lombok.Builder;

import com.app.notificationservice.shared.infrastructure.events.EventMessage;

/**
 * Mirror of post-command-service's CollabClosedEvent (rk.post.collab.closed); collabStatus is the producer's
 * ColabStatus name.
 */
@Builder
public record CollabClosedEvent(
        UUID id,
        UUID correlationId,
        Instant occurredAt,
        UUID collabId,
        String title,
        UUID createdBy,
        UUID closedBy,
        String collabStatus,
        Instant collabCreatedAt
) implements EventMessage {
}
