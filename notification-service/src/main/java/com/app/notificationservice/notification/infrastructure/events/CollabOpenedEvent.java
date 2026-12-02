package com.app.notificationservice.notification.infrastructure.events;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import lombok.Builder;

import com.app.notificationservice.shared.infrastructure.events.EventMessage;

/**
 * Mirror of post-command-service's CollabOpenedEvent (rk.post.collab.opened.post-created / .existing-post); the
 * enums are kept as their names.
 */
@Builder
public record CollabOpenedEvent(
        UUID id,
        UUID correlationId,
        Instant occurredAt,
        UUID collabId,
        String title,
        UUID createdBy,
        String collabStatus,
        Instant collabCreatedAt,
        String joinInstructions,
        String creatorMemberStatus,
        String creatorRole,
        Instant creatorMemberCreatedAt,
        UUID postId,
        UUID userId,
        UUID postCollabId,
        String postType,
        String description,
        Set<String> postTags,
        List<PostMediaEventPayload> media,
        Instant postCreatedAt,
        Instant postUpdatedAt,
        boolean withPostCreated
) implements EventMessage {
}
