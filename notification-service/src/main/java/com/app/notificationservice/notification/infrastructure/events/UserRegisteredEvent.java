package com.app.notificationservice.notification.infrastructure.events;

import java.time.Instant;
import java.util.UUID;

import lombok.Builder;

import com.app.notificationservice.shared.infrastructure.events.EventMessage;

/** Mirror of social-service's UserRegisteredEvent (rk.user.registered). */
@Builder
public record UserRegisteredEvent(
        UUID id,
        UUID correlationId,
        Instant occurredAt,
        UUID userId,
        String username,
        String email,
        UserBioEventPayload bio
) implements EventMessage {
}
