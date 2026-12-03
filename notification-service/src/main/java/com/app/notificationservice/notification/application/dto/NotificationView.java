package com.app.notificationservice.notification.application.dto;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import com.app.notificationservice.notification.domain.enums.NotificationType;
import com.app.notificationservice.shared.domain.model.pagination.KeysetPosition;

/**
 * One inbox item (a notification_groups row) with its display data joined from the read models in the same
 * query: the latest actor's current username and bare picture URL (null when the user is not projected or
 * deleted), the post's caption and bare cover thumbnail URL, the comment preview and the collab title (null
 * when the row is missing). URLs are never signed here: the response mapper signs them on the way out.
 */
public record NotificationView(
        UUID id,
        NotificationType type,
        Instant lastActivityAt,
        Instant readAt,
        UUID actorId,
        String actorUsername,
        String actorPictureUrl,
        int actorCount,
        UUID postId,
        String postCaption,
        String postCoverThumbnailUrl,
        UUID commentId,
        String commentPreview,
        UUID collabId,
        String collabTitle
) {

    public NotificationView {
        Objects.requireNonNull(id, "id must not be null");
        Objects.requireNonNull(type, "type must not be null");
        Objects.requireNonNull(lastActivityAt, "lastActivityAt must not be null");
        Objects.requireNonNull(actorId, "actorId must not be null");
    }

    public boolean read() {
        return readAt != null;
    }

    /** The keyset sort key of the inbox: (last_activity_at, id), newest first. */
    public KeysetPosition position() {
        return new KeysetPosition(lastActivityAt, id);
    }
}
