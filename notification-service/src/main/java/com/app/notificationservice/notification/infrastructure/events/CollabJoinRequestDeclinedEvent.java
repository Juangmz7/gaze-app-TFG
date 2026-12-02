package com.app.notificationservice.notification.infrastructure.events;

import java.time.Instant;
import java.util.UUID;

import lombok.Builder;

import com.app.notificationservice.shared.infrastructure.events.EventMessage;

/**
 * Mirror of post-command-service's CollabJoinRequestDeclinedEvent (rk.post.collab.request.declined); the enums are
 * kept as their names.
 */
@Builder
public record CollabJoinRequestDeclinedEvent(
        UUID id,
        UUID correlationId,
        Instant occurredAt,
        UUID collabId,
        UUID userId,
        UUID declinedBy,
        String collabMemberStatus,
        String role,
        Instant memberCreatedAt
) implements EventMessage {
}
