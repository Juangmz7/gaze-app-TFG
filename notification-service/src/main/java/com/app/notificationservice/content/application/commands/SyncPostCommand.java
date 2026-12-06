package com.app.notificationservice.content.application.commands;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.app.notificationservice.content.domain.model.PostMedia;

public record SyncPostCommand(
        UUID eventId,
        UUID correlationId,
        Instant occurredAt,
        UUID postId,
        UUID ownerId,
        String caption,
        List<PostMedia> media
) {
}
