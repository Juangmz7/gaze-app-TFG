package com.app.notificationservice.notification.application.commands;

import java.util.Objects;

import com.app.notificationservice.notification.domain.model.valueobj.NotificationGroupId;
import com.app.notificationservice.notification.domain.model.valueobj.RecipientId;

public record GetNotificationQuery(RecipientId recipientId, NotificationGroupId notificationId) {

    public GetNotificationQuery {
        Objects.requireNonNull(recipientId, "recipientId must not be null");
        Objects.requireNonNull(notificationId, "notificationId must not be null");
    }
}
