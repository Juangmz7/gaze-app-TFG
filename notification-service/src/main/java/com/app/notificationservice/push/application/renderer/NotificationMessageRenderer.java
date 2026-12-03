package com.app.notificationservice.push.application.renderer;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.app.notificationservice.notification.domain.enums.NotificationType;
import com.app.notificationservice.push.application.dto.PushDeliveryView;

/**
 * English push texts in the tone of the mobile inbox, rendered from the inbox item (group) as it is when the
 * push is sent: latest actor, number of distinct actors, latest comment preview. One actor reads like a
 * single notification ("alice liked your post"), two name both ("alice and bob liked your post"), more count
 * the others ("alice and 4 others liked your post"). Every push of an item shares the collapse key
 * {@code group:{groupId}}, so the phone keeps one notification per item, replaced by the newer text. The
 * payload holds ids, short texts and counts only: never emails or (signed) picture URLs.
 */
@Component
public class NotificationMessageRenderer {

    static final int MAX_TEXT_LENGTH = 100;
    static final String UNKNOWN_ACTOR = "Someone";
    private static final String ELLIPSIS = "…";

    public RenderedPush render(PushDeliveryView view) {
        var actors = actors(view);
        return new RenderedPush(
                title(view.type(), view.actorCount() > 1),
                body(view, actors),
                badge(view.unreadCount()),
                collapseKey(view.groupId()),
                data(view)
        );
    }

    private static String title(NotificationType type, boolean severalActors) {
        return switch (type) {
            case FOLLOW -> severalActors ? "New followers" : "New follower";
            case POST_LIKE, COMMENT_LIKE -> severalActors ? "New likes" : "New like";
            case POST_COMMENT -> severalActors ? "New comments" : "New comment";
            case COMMENT_REPLY -> severalActors ? "New replies" : "New reply";
            case POST_SHARE -> severalActors ? "New reposts" : "New repost";
            case COLLAB_REQUEST -> "Collaboration request";
            case COLLAB_REQUEST_ACCEPTED -> "Request accepted";
            case COLLAB_REQUEST_DECLINED -> "Request declined";
        };
    }

    private static String body(PushDeliveryView view, String actors) {
        var preview = truncate(view.commentPreview());
        var collabTitle = truncate(view.collabTitle());
        return switch (view.type()) {
            case FOLLOW -> String.format("%s started following you", actors);
            case POST_LIKE -> String.format("%s liked your post", actors);
            case POST_COMMENT -> preview == null
                    ? String.format("%s commented on your post", actors)
                    : String.format("%s commented: %s", actors, preview);
            case COMMENT_REPLY -> preview == null
                    ? String.format("%s replied to your comment", actors)
                    : String.format("%s replied to your comment: %s", actors, preview);
            case COMMENT_LIKE -> preview == null
                    ? String.format("%s liked your comment", actors)
                    : String.format("%s liked your comment: %s", actors, preview);
            case POST_SHARE -> String.format("%s reposted your post", actors);
            case COLLAB_REQUEST -> String.format("%s wants to join %s", actors, orDefault(collabTitle, "your collab"));
            case COLLAB_REQUEST_ACCEPTED -> String.format("%s accepted your request to join %s",
                    actors, orDefault(collabTitle, "the collab"));
            case COLLAB_REQUEST_DECLINED -> String.format("%s declined your request to join %s",
                    actors, orDefault(collabTitle, "the collab"));
        };
    }

    /** "alice", "alice and bob" (or "alice and 1 other" when bob is unknown), "alice and 4 others". */
    private static String actors(PushDeliveryView view) {
        var actor = actorName(view.actorUsername());
        var others = view.actorCount() - 1;
        if (others < 1) {
            return actor;
        }
        if (others == 1) {
            var otherActor = view.otherActorUsername();
            return otherActor == null || otherActor.isBlank()
                    ? String.format("%s and 1 other", actor)
                    : String.format("%s and %s", actor, otherActor);
        }
        return String.format("%s and %d others", actor, others);
    }

    private static String collapseKey(UUID groupId) {
        return String.format("group:%s", groupId);
    }

    /** String values only, absent keys omitted; notificationId is the inbox item id of the list endpoints. */
    private static Map<String, String> data(PushDeliveryView view) {
        var data = new LinkedHashMap<String, String>();
        data.put("notificationId", view.groupId().toString());
        data.put("type", view.type().name());
        data.put("category", view.type().category().name().toLowerCase(Locale.ROOT));
        putIfPresent(data, "actorId", view.actorId());
        if (view.actorCount() > 0) {
            data.put("actorCount", Integer.toString(view.actorCount()));
        }
        putIfPresent(data, "postId", view.postId());
        putIfPresent(data, "commentId", view.commentId());
        putIfPresent(data, "collabId", view.collabId());
        putIfPresent(data, "lastActivityAt", view.lastActivityAt());
        return data;
    }

    private static void putIfPresent(Map<String, String> data, String key, UUID value) {
        if (value != null) {
            data.put(key, value.toString());
        }
    }

    private static void putIfPresent(Map<String, String> data, String key, Instant value) {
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
