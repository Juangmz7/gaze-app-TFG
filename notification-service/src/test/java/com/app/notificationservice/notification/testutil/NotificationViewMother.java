package com.app.notificationservice.notification.testutil;

import java.time.Instant;
import java.util.UUID;

import com.app.notificationservice.notification.application.dto.NotificationView;
import com.app.notificationservice.notification.domain.enums.NotificationType;

/** Inbox items as the inbox repository reads them (bare URLs); every target filled unless stated. */
public final class NotificationViewMother {

    public static final Instant LAST_ACTIVITY_AT = Instant.parse("2026-12-01T10:15:30.123456Z");
    public static final String PICTURE_URL = "https://cdn.example.com/avatars/alice.jpg";
    public static final String COVER_URL = "https://cdn.example.com/posts/cover.jpg";

    private NotificationViewMother() {
    }

    /** An unread item of {@code type} whose row holds every target and every display value. */
    public static NotificationView unread(NotificationType type) {
        return new NotificationView(UUID.randomUUID(), type, LAST_ACTIVITY_AT, null, UUID.randomUUID(), "alice",
                PICTURE_URL, 3, UUID.randomUUID(), "caption", COVER_URL, UUID.randomUUID(), "preview",
                UUID.randomUUID(), "collab title");
    }

    public static NotificationView read(NotificationType type, Instant readAt) {
        var view = unread(type);
        return new NotificationView(view.id(), view.type(), view.lastActivityAt(), readAt, view.actorId(),
                view.actorUsername(), view.actorPictureUrl(), view.actorCount(), view.postId(), view.postCaption(),
                view.postCoverThumbnailUrl(), view.commentId(), view.commentPreview(), view.collabId(),
                view.collabTitle());
    }

    /** A POST_LIKE whose actor and post were never projected (LEFT JOINs returned nulls). */
    public static NotificationView withoutDisplayData(NotificationType type) {
        return new NotificationView(UUID.randomUUID(), type, LAST_ACTIVITY_AT, null, UUID.randomUUID(), null, null,
                1, UUID.randomUUID(), null, null, null, null, null, null);
    }
}
