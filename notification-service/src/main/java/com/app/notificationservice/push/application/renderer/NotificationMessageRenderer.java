package com.app.notificationservice.push.application.renderer;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.app.notificationservice.notification.domain.enums.NotificationType;
import com.app.notificationservice.push.application.dto.PushDeliveryView;

/**
 * English push texts in the tone of the mobile inbox, built from the current read models. The payload
 * holds ids, short texts and the unread count only: never emails or (signed) picture URLs.
 */
@Component
public class NotificationMessageRenderer {

    static final int MAX_TEXT_LENGTH = 100;
    static final String UNKNOWN_ACTOR = "Someone";
    private static final String ELLIPSIS = "…";

    public RenderedPush render(PushDeliveryView view) {
        var actor = actorName(view.actorUsername());
        return new RenderedPush(
                title(view.type()),
                body(view, actor),
                badge(view.unreadCount()),
                collapseKey(view),
                data(view)
        );
    }

    private static String title(NotificationType type) {
        return switch (type) {
            case FOLLOW -> "New follower";
            case POST_LIKE, COMMENT_LIKE -> "New like";
            case POST_COMMENT -> "New comment";
            case COMMENT_REPLY -> "New reply";
            case POST_SHARE -> "New repost";
            case COLLAB_REQUEST -> "Collaboration request";
            case COLLAB_REQUEST_ACCEPTED -> "Request accepted";
            case COLLAB_REQUEST_DECLINED -> "Request declined";
        };
    }

    private static String body(PushDeliveryView view, String actor) {
        var preview = truncate(view.commentPreview());
        var collabTitle = truncate(view.collabTitle());
        return switch (view.type()) {
            case FOLLOW -> String.format("%s started following you", actor);
            case POST_LIKE -> String.format("%s liked your post", actor);
            case POST_COMMENT -> preview == null
                    ? String.format("%s commented on your post", actor)
                    : String.format("%s commented: %s", actor, preview);
            case COMMENT_REPLY -> preview == null
                    ? String.format("%s replied to your comment", actor)
                    : String.format("%s replied to your comment: %s", actor, preview);
            case COMMENT_LIKE -> preview == null
                    ? String.format("%s liked your comment", actor)
                    : String.format("%s liked your comment: %s", actor, preview);
            case POST_SHARE -> String.format("%s reposted your post", actor);
            case COLLAB_REQUEST -> String.format("%s wants to join %s", actor, orDefault(collabTitle, "your collab"));
            case COLLAB_REQUEST_ACCEPTED -> String.format("%s accepted your request to join %s",
                    actor, orDefault(collabTitle, "the collab"));
            case COLLAB_REQUEST_DECLINED -> String.format("%s declined your request to join %s",
                    actor, orDefault(collabTitle, "the collab"));
        };
    }

    /** Pushes about the same target share a key, so the device groups them. */
    private static String collapseKey(PushDeliveryView view) {
        return switch (view.type()) {
            case FOLLOW -> String.format("user:%s", view.actorId());
            case POST_LIKE, POST_COMMENT, COMMENT_REPLY, COMMENT_LIKE, POST_SHARE ->
                    String.format("post:%s", view.postId());
            case COLLAB_REQUEST, COLLAB_REQUEST_ACCEPTED, COLLAB_REQUEST_DECLINED ->
                    String.format("collab:%s", view.collabId());
        };
    }

    private static Map<String, String> data(PushDeliveryView view) {
        var data = new LinkedHashMap<String, String>();
        data.put("notificationId", view.notificationId().toString());
        data.put("type", view.type().name());
        putIfPresent(data, "actorId", view.actorId());
        putIfPresent(data, "postId", view.postId());
        putIfPresent(data, "commentId", view.commentId());
        putIfPresent(data, "collabId", view.collabId());
        return data;
    }

    private static void putIfPresent(Map<String, String> data, String key, UUID value) {
        if (value != null) {
            data.put(key, value.toString());
        }
    }

    private static int badge(long unreadCount) {
        return (int) Math.clamp(unreadCount, 0, Integer.MAX_VALUE);
    }

    private static String actorName(String username) {
        return username == null || username.isBlank() ? UNKNOWN_ACTOR : username;
    }

    private static String orDefault(String value, String fallback) {
        return value == null ? fallback : value;
    }

    /** At most {@link #MAX_TEXT_LENGTH} characters (code points), ending with an ellipsis when cut. */
    static String truncate(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        var trimmed = text.strip();
        if (trimmed.codePointCount(0, trimmed.length()) <= MAX_TEXT_LENGTH) {
            return trimmed;
        }
        var end = trimmed.offsetByCodePoints(0, MAX_TEXT_LENGTH - 1);
        return String.format("%s%s", trimmed.substring(0, end).stripTrailing(), ELLIPSIS);
    }
}
