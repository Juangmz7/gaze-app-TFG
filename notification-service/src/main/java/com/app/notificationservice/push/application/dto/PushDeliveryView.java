package com.app.notificationservice.push.application.dto;

import java.time.Instant;
import java.util.UUID;

import com.app.notificationservice.device.domain.enums.DevicePlatform;
import com.app.notificationservice.notification.domain.enums.NotificationType;

/**
 * What a claimed delivery needs, read in one short query right before sending: its inbox item (group) as
 * it is now (null fields when every notification of it was removed), the display data from the read
 * models, the recipient's unread count and the device (null fields when it was unregistered).
 * {@code otherActorUsername} is only read for an item of exactly two actors.
 */
public record PushDeliveryView(
        UUID deliveryId,
        UUID groupId,
        NotificationType type,
        UUID recipientId,
        UUID actorId,
        int actorCount,
        String actorUsername,
        String otherActorUsername,
        UUID postId,
        UUID commentId,
        UUID collabId,
        String commentPreview,
        String collabTitle,
        Instant lastActivityAt,
        Instant readAt,
        Instant firstPendingAt,
        long unreadCount,
        UUID deviceId,
        UUID deviceUserId,
        String token,
        DevicePlatform platform,
        boolean deviceActive
) {

    public boolean groupExists() {
        return groupId != null;
    }

    /** The user opened the item in the app after the activity this delivery coalesces started. */
    public boolean readSinceFirstPending() {
        return readAt != null && firstPendingAt != null && !readAt.isBefore(firstPendingAt);
    }

    public boolean deviceExists() {
        return deviceId != null;
    }

    /** The device still belongs to the recipient (a token moves to the last user that registers it). */
    public boolean deviceOwnedByRecipient() {
        return deviceUserId != null && deviceUserId.equals(recipientId);
    }
}
