package com.app.notificationservice.notification.infrastructure.events;

import java.time.Instant;
import java.util.UUID;

import lombok.Builder;

import com.app.notificationservice.shared.infrastructure.events.EventMessage;

/**
 * Mirror of post-command-service's CollabJoinRequestDeletedEvent (rk.post.collab.request.deleted); the enums are
 * kept as their names.
 */
@Builder
public record CollabJoinRequestDeletedEvent(
        UUID id,
        UUID correlationId,
        Instant occurredAt,
        UUID collabId,
        UUID userId,
        UUID deletedBy,
        String collabMemberStatus,
        String role,
        Instant memberCreatedAt
) implements EventMessage {
}
