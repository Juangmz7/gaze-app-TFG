package com.app.notificationservice.notification.application.commands;

import java.time.Instant;
import java.util.UUID;

import com.app.notificationservice.notification.domain.enums.NotificationType;
import com.app.notificationservice.notification.domain.model.valueobj.NotificationTarget;

/** A resolved notification: the recipient and target are already known from the read models. */
public record CreateNotificationCommand(
        UUID eventId,
        UUID correlationId,
        Instant occurredAt,
        NotificationType type,
        UUID recipientId,
        UUID actorId,
        NotificationTarget target
) {
}
