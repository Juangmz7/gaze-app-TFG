package com.app.notificationservice.push.testutil;

import java.util.Objects;
import java.util.UUID;

import com.app.notificationservice.device.domain.enums.DevicePlatform;
import com.app.notificationservice.notification.domain.enums.NotificationType;
import com.app.notificationservice.push.application.dto.PushDeliveryView;

/** Views of a claimed delivery: deliverable by default, with named variants for every skip reason. */
public final class PushDeliveryViewMother {

    public static final UUID DELIVERY_ID = UUID.fromString("00000000-0000-0000-0000-0000000000d1");
    public static final UUID NOTIFICATION_ID = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    public static final UUID RECIPIENT_ID = UUID.fromString("00000000-0000-0000-0000-0000000000b1");
    public static final UUID ACTOR_ID = UUID.fromString("00000000-0000-0000-0000-0000000000c1");
    public static final UUID POST_ID = UUID.fromString("00000000-0000-0000-0000-0000000000e1");
    public static final UUID COMMENT_ID = UUID.fromString("00000000-0000-0000-0000-0000000000f1");
    public static final UUID COLLAB_ID = UUID.fromString("00000000-0000-0000-0000-0000000000f2");
    public static final UUID DEVICE_ID = UUID.fromString("00000000-0000-0000-0000-0000000000f3");
    public static final String TOKEN = "ExponentPushToken[abcdefghij123456]";
    public static final String USERNAME = "alice";
    public static final String PREVIEW = "Lovely light";
    public static final String COLLAB_TITLE = "Night walks";
    public static final long UNREAD_COUNT = 3;

    private PushDeliveryViewMother() {
    }

    public static PushDeliveryView postLike() {
        return of(NotificationType.POST_LIKE);
    }

    /** A deliverable view of {@code type}, with the targets the type uses and current display data. */
    public static PushDeliveryView of(NotificationType type) {
        return withDisplay(type, USERNAME, PREVIEW, COLLAB_TITLE);
    }

    public static PushDeliveryView withDisplay(
            NotificationType type, String actorUsername, String commentPreview, String collabTitle) {
        var postId = usesPost(type) ? POST_ID : null;
        var commentId = usesComment(type) ? COMMENT_ID : null;
        var collabId = usesCollab(type) ? COLLAB_ID : null;
        return new PushDeliveryView(DELIVERY_ID, NOTIFICATION_ID, Objects.requireNonNull(type), RECIPIENT_ID,
                ACTOR_ID, postId, commentId, collabId, actorUsername, commentPreview, collabTitle, UNREAD_COUNT,
                DEVICE_ID, RECIPIENT_ID, TOKEN, DevicePlatform.IOS, true);
    }

    /** An undo or a block deleted the notification: the LEFT JOIN reads null columns. */
    public static PushDeliveryView notificationDeleted() {
        return new PushDeliveryView(DELIVERY_ID, null, null, null, null, null, null, null, null, null, null, 0,
                DEVICE_ID, RECIPIENT_ID, TOKEN, DevicePlatform.IOS, true);
    }

    public static PushDeliveryView deviceUnregistered() {
        var view = postLike();
        return new PushDeliveryView(view.deliveryId(), view.notificationId(), view.type(), view.recipientId(),
                view.actorId(), view.postId(), null, null, USERNAME, null, null, UNREAD_COUNT,
                null, null, null, null, false);
    }

    public static PushDeliveryView deviceInactive() {
        return withDevice(RECIPIENT_ID, false);
    }

    /** The token was registered again by another user after the delivery was enqueued. */
    public static PushDeliveryView deviceOwnedBy(UUID userId) {
        return withDevice(Objects.requireNonNull(userId), true);
    }

    private static PushDeliveryView withDevice(UUID deviceUserId, boolean active) {
        var view = postLike();
        return new PushDeliveryView(view.deliveryId(), view.notificationId(), view.type(), view.recipientId(),
                view.actorId(), view.postId(), null, null, USERNAME, null, null, UNREAD_COUNT,
                DEVICE_ID, deviceUserId, TOKEN, DevicePlatform.IOS, active);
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
