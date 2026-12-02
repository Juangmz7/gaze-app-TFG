package com.app.notificationservice.content.application.commands;

import java.time.Instant;
import java.util.UUID;

public record DeletePostCommand(
        UUID eventId,
        UUID correlationId,
        Instant occurredAt,
        UUID postId,
        UUID ownerId
) {
}
