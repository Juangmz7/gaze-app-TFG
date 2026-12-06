package com.app.notificationservice.user.application.commands;

import java.time.Instant;
import java.util.UUID;

public record UnblockUserCommand(
        UUID eventId,
        UUID correlationId,
        Instant occurredAt,
        UUID blockerId,
        UUID blockedId
) {
}
