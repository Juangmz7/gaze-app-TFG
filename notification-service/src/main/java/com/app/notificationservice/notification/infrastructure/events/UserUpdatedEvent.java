package com.app.notificationservice.notification.infrastructure.events;

import java.time.Instant;
import java.util.UUID;

import lombok.Builder;

import com.app.notificationservice.shared.infrastructure.events.EventMessage;

/** Mirror of social-service's UserUpdatedEvent (rk.user.updated); pictureUrl is the bare blob URL. */
@Builder
public record UserUpdatedEvent(
        UUID id,
        UUID correlationId,
        Instant occurredAt,
        UUID userId,
        String username,
        String email,
        UserBioEventPayload bio,
        String pictureUrl,
        String accountStatus,
        Instant createdAt,
        Instant updatedAt
) implements EventMessage {
}
