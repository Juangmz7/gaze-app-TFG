package com.app.notificationservice.user.application.commands;

import java.time.Instant;
import java.util.UUID;

public record DeleteUserCommand(
        UUID eventId,
        UUID correlationId,
        Instant occurredAt,
        UUID userId
) {
}
