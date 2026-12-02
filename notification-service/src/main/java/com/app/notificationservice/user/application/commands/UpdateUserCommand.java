package com.app.notificationservice.user.application.commands;

import java.time.Instant;
import java.util.UUID;

public record UpdateUserCommand(
        UUID eventId,
        UUID correlationId,
        Instant occurredAt,
        UUID userId,
        String username,
        String pictureUrl,
        String accountStatus
) {
}
