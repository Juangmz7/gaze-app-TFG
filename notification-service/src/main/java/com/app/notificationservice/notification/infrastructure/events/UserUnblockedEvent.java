package com.app.notificationservice.notification.infrastructure.events;

import java.time.Instant;
import java.util.UUID;

import lombok.Builder;

import com.app.notificationservice.shared.infrastructure.events.EventMessage;

/** Mirror of social-service's UserUnblockedEvent (rk.user.block.deleted). */
@Builder
public record UserUnblockedEvent(
        UUID id,
        UUID correlationId,
        Instant occurredAt,
        UUID blockerUserId,
        UUID blockedUserId
) implements EventMessage {
}
