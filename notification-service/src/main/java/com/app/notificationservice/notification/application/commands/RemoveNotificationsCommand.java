package com.app.notificationservice.notification.application.commands;

import java.util.UUID;

import com.app.notificationservice.notification.domain.model.NotificationRemoval;

public record RemoveNotificationsCommand(
        UUID eventId,
        UUID correlationId,
        NotificationRemoval removal
) {
}
