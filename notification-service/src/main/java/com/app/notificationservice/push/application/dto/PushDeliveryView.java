package com.app.notificationservice.push.application.dto;

import java.util.UUID;

import com.app.notificationservice.device.domain.enums.DevicePlatform;
import com.app.notificationservice.notification.domain.enums.NotificationType;

/**
 * What a claimed delivery needs, read in one short query right before sending: its notification (null
 * fields when an undo or a block deleted it), the display data from the read models, the recipient's
 * unread count and the device (null fields when it was unregistered).
 */
public record PushDeliveryView(
        UUID deliveryId,
        UUID notificationId,
        NotificationType type,
        UUID recipientId,
        UUID actorId,
        UUID postId,
        UUID commentId,
        UUID collabId,
        String actorUsername,
        String commentPreview,
        String collabTitle,
        long unreadCount,
        UUID deviceId,
        UUID deviceUserId,
        String token,
        DevicePlatform platform,
        boolean deviceActive
) {

    public boolean notificationExists() {
        return notificationId != null;
    }

    public boolean deviceExists() {
        return deviceId != null;
    }

    /** The device still belongs to the recipient (a token moves to the last user that registers it). */
    public boolean deviceOwnedByRecipient() {
        return deviceUserId != null && deviceUserId.equals(recipientId);
    }
}
