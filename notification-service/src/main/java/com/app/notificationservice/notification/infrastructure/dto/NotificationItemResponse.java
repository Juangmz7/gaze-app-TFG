package com.app.notificationservice.notification.infrastructure.dto;

import java.time.Instant;
import java.util.UUID;

import com.app.notificationservice.notification.domain.enums.NotificationType;

/**
 * One inbox item. {@code id} is the item (group) id; {@code createdAt} is its last activity, what the app
 * shows as "time ago"; {@code category} is the lowercase filter that lists it (likes, comments,
 * collaborations) or {@code other}. {@code post}, {@code commentId} / {@code preview} and {@code collabId}
 * / {@code collabTitle} are null for the types that have none.
 */
public record NotificationItemResponse(
        UUID id,
        NotificationType type,
        String category,
        Instant createdAt,
        boolean read,
        Instant readAt,
        NotificationActorResponse actor,
        int actorCount,
        NotificationPostResponse post,
        UUID commentId,
        String preview,
        UUID collabId,
        String collabTitle
) {
}
