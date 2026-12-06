package com.app.notificationservice.push.testutil;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import com.app.notificationservice.device.domain.enums.DevicePlatform;
import com.app.notificationservice.notification.domain.enums.NotificationType;
import com.app.notificationservice.push.application.dto.PushDeliveryView;

/**
 * Views of a claimed delivery of an inbox item: deliverable by default (one actor, unread), with named
 * variants for the actor counts and every skip reason.
 */
public final class PushDeliveryViewMother {

    public static final UUID DELIVERY_ID = UUID.fromString("00000000-0000-0000-0000-0000000000d1");
    public static final UUID GROUP_ID = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    public static final UUID RECIPIENT_ID = UUID.fromString("00000000-0000-0000-0000-0000000000b1");
    public static final UUID ACTOR_ID = UUID.fromString("00000000-0000-0000-0000-0000000000c1");
    public static final UUID POST_ID = UUID.fromString("00000000-0000-0000-0000-0000000000e1");
    public static final UUID COMMENT_ID = UUID.fromString("00000000-0000-0000-0000-0000000000f1");
    public static final UUID COLLAB_ID = UUID.fromString("00000000-0000-0000-0000-0000000000f2");
    public static final UUID DEVICE_ID = UUID.fromString("00000000-0000-0000-0000-0000000000f3");
    public static final String TOKEN = "ExponentPushToken[abcdefghij123456]";
    public static final String USERNAME = "alice";
    public static final String OTHER_USERNAME = "bob";
    public static final String PREVIEW = "Lovely light";
    public static final String COLLAB_TITLE = "Night walks";
    public static final long UNREAD_COUNT = 3;
    public static final Instant FIRST_PENDING_AT = Instant.parse("2026-12-03T10:00:00Z");
    public static final Instant LAST_ACTIVITY_AT = Instant.parse("2026-12-03T09:59:58.123456Z");

    private PushDeliveryViewMother() {
    }

    public static PushDeliveryView postLike() {
        return of(NotificationType.POST_LIKE);
    }

    /** A deliverable view of {@code type} with one actor, the targets the type uses and current display data. */
    public static PushDeliveryView of(NotificationType type) {
        return withDisplay(type, USERNAME, PREVIEW, COLLAB_TITLE);
    }

    public static PushDeliveryView withDisplay(
            NotificationType type, String actorUsername, String commentPreview, String collabTitle) {
        return build(type, 1, actorUsername, null, commentPreview, collabTitle, null);
    }

    /** An item of {@code actorCount} distinct actors; {@code otherActorUsername} is only read for two. */
    public static PushDeliveryView withActors(
            NotificationType type, int actorCount, String actorUsername, String otherActorUsername) {
        return build(type, actorCount, actorUsername, otherActorUsername, PREVIEW, COLLAB_TITLE, null);
    }

    /** The user opened the item in the app at {@code readAt}. */
    public static PushDeliveryView readAt(Instant readAt) {
        return build(NotificationType.POST_LIKE, 1, USERNAME, null, null, null, Objects.requireNonNull(readAt));
    }

    /** Every notification of the item was removed: the LEFT JOIN on the group reads null columns. */
    public static PushDeliveryView groupDeleted() {
        return new PushDeliveryView(DELIVERY_ID, null, null, null, null, 0, null, null, null, null, null, null,
                null, null, null, FIRST_PENDING_AT, 0, DEVICE_ID, RECIPIENT_ID, TOKEN, DevicePlatform.IOS, true);
    }

    public static PushDeliveryView deviceUnregistered() {
        return withDevice(null, null, null, false);
    }

    public static PushDeliveryView deviceInactive() {
        return withDevice(DEVICE_ID, RECIPIENT_ID, TOKEN, false);
    }

    /** The token was registered again by another user after the delivery was scheduled. */
    public static PushDeliveryView deviceOwnedBy(UUID userId) {
        return withDevice(DEVICE_ID, Objects.requireNonNull(userId), TOKEN, true);
    }

    private static PushDeliveryView withDevice(UUID deviceId, UUID deviceUserId, String token, boolean active) {
        return new PushDeliveryView(DELIVERY_ID, GROUP_ID, NotificationType.POST_LIKE, RECIPIENT_ID, ACTOR_ID, 1,
                USERNAME, null, POST_ID, null, null, null, null, LAST_ACTIVITY_AT, null, FIRST_PENDING_AT,
                UNREAD_COUNT, deviceId, deviceUserId, token, token == null ? null : DevicePlatform.IOS, active);
    }

    private static PushDeliveryView build(NotificationType type, int actorCount, String actorUsername,
                                          String otherActorUsername, String commentPreview, String collabTitle,
                                          Instant readAt) {
        Objects.requireNonNull(type);
        var postId = usesPost(type) ? POST_ID : null;
        var commentId = usesComment(type) ? COMMENT_ID : null;
        var collabId = usesCollab(type) ? COLLAB_ID : null;
        return new PushDeliveryView(DELIVERY_ID, GROUP_ID, type, RECIPIENT_ID, ACTOR_ID, actorCount, actorUsername,
                otherActorUsername, postId, commentId, collabId, commentPreview, collabTitle, LAST_ACTIVITY_AT,
                readAt, FIRST_PENDING_AT, UNREAD_COUNT, DEVICE_ID, RECIPIENT_ID, TOKEN, DevicePlatform.IOS, true);
    }

    private static boolean usesPost(NotificationType type) {
        return switch (type) {
            case POST_LIKE, POST_COMMENT, COMMENT_REPLY, COMMENT_LIKE, POST_SHARE -> true;
            default -> false;
        };
    }

    private static boolean usesComment(NotificationType type) {
        return switch (type) {
            case POST_COMMENT, COMMENT_REPLY, COMMENT_LIKE -> true;
            default -> false;
        };
    }

    private static boolean usesCollab(NotificationType type) {
        return switch (type) {
            case COLLAB_REQUEST, COLLAB_REQUEST_ACCEPTED, COLLAB_REQUEST_DECLINED -> true;
            default -> false;
        };
    }
}
