package com.app.notificationservice.notification.infrastructure.mapper;

import java.util.Locale;
import java.util.Objects;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import com.app.notificationservice.notification.application.dto.NotificationView;
import com.app.notificationservice.notification.domain.enums.NotificationType;
import com.app.notificationservice.notification.infrastructure.dto.NotificationActorResponse;
import com.app.notificationservice.notification.infrastructure.dto.NotificationItemResponse;
import com.app.notificationservice.notification.infrastructure.dto.NotificationPostResponse;
import com.app.notificationservice.shared.application.media.MediaReadUrlSigner;

/**
 * Builds the inbox item the app renders, and is the one place that read-signs its URLs (actor picture,
 * post cover): they are signed on the way out, never stored, cached or logged signed. Which targets an item
 * carries follows its type, whatever the row holds.
 */
@Component
@RequiredArgsConstructor
public class NotificationResponseMapper {

    private final MediaReadUrlSigner mediaReadUrlSigner;

    public NotificationItemResponse toResponse(NotificationView view) {
        Objects.requireNonNull(view, "view must not be null");
        var shape = Shape.of(view.type());
        return new NotificationItemResponse(
                view.id(),
                view.type(),
                view.type().category().name().toLowerCase(Locale.ROOT),
                view.lastActivityAt(),
                view.read(),
                view.readAt(),
                toActor(view),
                view.actorCount(),
                shape.post() ? toPost(view) : null,
                shape.comment() ? view.commentId() : null,
                shape.comment() ? view.commentPreview() : null,
                shape.collab() ? view.collabId() : null,
                shape.collab() ? view.collabTitle() : null
        );
    }

    private NotificationActorResponse toActor(NotificationView view) {
        return new NotificationActorResponse(
                view.actorId(), view.actorUsername(), mediaReadUrlSigner.signReadUrl(view.actorPictureUrl()));
    }

    private NotificationPostResponse toPost(NotificationView view) {
        if (view.postId() == null) {
            return null;
        }
        return new NotificationPostResponse(
                view.postId(), view.postCaption(), mediaReadUrlSigner.signReadUrl(view.postCoverThumbnailUrl()));
    }

    private record Shape(boolean post, boolean comment, boolean collab) {

        static Shape of(NotificationType type) {
            return switch (type) {
                case FOLLOW -> new Shape(false, false, false);
                case POST_LIKE, POST_SHARE -> new Shape(true, false, false);
                case POST_COMMENT, COMMENT_REPLY, COMMENT_LIKE -> new Shape(true, true, false);
                case COLLAB_REQUEST, COLLAB_REQUEST_ACCEPTED, COLLAB_REQUEST_DECLINED -> new Shape(false, false, true);
            };
        }
    }
}
