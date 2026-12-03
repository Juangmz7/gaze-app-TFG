package com.app.notificationservice.notification.infrastructure.events;

import java.time.Instant;
import java.util.UUID;

import lombok.Builder;

import com.app.notificationservice.shared.infrastructure.events.EventMessage;

/**
 * Mirror of post-command-service's CollabJoinRequestAcceptedEvent (rk.post.collab.request.accepted); the enums are
 * kept as their names.
 */
@Builder
public record CollabJoinRequestAcceptedEvent(
        UUID id,
        UUID correlationId,
        Instant occurredAt,
        UUID collabId,
        UUID userId,
        UUID acceptedBy,
        String collabMemberStatus,
        String role,
        Instant memberCreatedAt
) implements EventMessage {
}
