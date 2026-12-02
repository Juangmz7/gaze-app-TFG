package com.app.notificationservice.notification.infrastructure.events;

import java.time.Instant;
import java.util.UUID;

import lombok.Builder;

import com.app.notificationservice.shared.infrastructure.events.EventMessage;

/**
 * Mirror of post-command-service's PostLikeCreatedEvent (rk.post.like.created); source is the producer's
 * PostLikeSource name.
 */
@Builder
public record PostLikeCreatedEvent(
        UUID id,
        UUID correlationId,
        Instant occurredAt,
        UUID postId,
        UUID userId,
        String source,
        int feedPosition,
        Instant createdAt
) implements EventMessage {
}
