package com.app.notificationservice.notification.infrastructure.events;

import java.time.Instant;
import java.util.UUID;

import lombok.Builder;

import com.app.notificationservice.shared.infrastructure.events.EventMessage;

/** Mirror of social-service's UserUnfollowedEvent (rk.user.follow.deleted). */
@Builder
public record UserUnfollowedEvent(
        UUID id,
        UUID correlationId,
        Instant occurredAt,
        UUID followerUserId,
        UUID followedUserId
) implements EventMessage {
}
