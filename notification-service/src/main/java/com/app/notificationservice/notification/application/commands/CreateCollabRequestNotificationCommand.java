package com.app.notificationservice.notification.application.commands;

import java.time.Instant;
import java.util.UUID;

public record CreateCollabRequestNotificationCommand(
        UUID eventId,
        UUID correlationId,
        Instant occurredAt,
        UUID collabId,
        UUID requesterId
) {
}
