package com.app.notificationservice.notification.infrastructure.events;

import java.time.Instant;
import java.util.UUID;

import lombok.Builder;

import com.app.notificationservice.shared.infrastructure.events.EventMessage;

/** Mirror of social-service's UserBlockedEvent (rk.user.block.created). */
@Builder
public record UserBlockedEvent(
        UUID id,
        UUID correlationId,
        Instant occurredAt,
        UUID blockerUserId,
        UUID blockedUserId
) implements EventMessage {
}
