package com.app.notificationservice.content.application.commands;

import java.time.Instant;
import java.util.UUID;

public record SyncCollabCommand(
        UUID eventId,
        UUID correlationId,
        Instant occurredAt,
        UUID collabId,
        UUID ownerId,
        String title,
        String status
) {
}
