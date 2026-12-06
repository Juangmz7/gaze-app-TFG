package com.app.notificationservice.notification.infrastructure.events;

import java.time.Instant;
import java.util.UUID;

import lombok.Builder;

import com.app.notificationservice.shared.infrastructure.events.EventMessage;

/** Mirror of social-service's UserFollowedEvent (rk.user.follow.created). */
@Builder
public record UserFollowedEvent(
        UUID id,
        UUID correlationId,
        Instant occurredAt,
        UUID followerUserId,
        UUID followedUserId
) implements EventMessage {
}
