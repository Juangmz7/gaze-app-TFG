package com.app.notificationservice.notification.infrastructure.events;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import lombok.Builder;

import com.app.notificationservice.shared.infrastructure.events.EventMessage;

/** Mirror of post-command-service's PostUpdatedEvent (rk.post.updated); postType is the producer's PostType name. */
@Builder
public record PostUpdatedEvent(
        UUID id,
        UUID correlationId,
        Instant occurredAt,
        UUID postId,
        UUID userId,
        UUID collabId,
        String postType,
        String description,
        Set<String> postTags,
        List<PostMediaEventPayload> media,
        Instant createdAt,
        Instant updatedAt
) implements EventMessage {
}
