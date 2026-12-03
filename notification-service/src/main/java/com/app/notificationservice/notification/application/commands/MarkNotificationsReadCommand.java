package com.app.notificationservice.notification.application.commands;

import java.time.Instant;
import java.util.Objects;

import com.app.notificationservice.notification.domain.model.valueobj.NotificationIds;
import com.app.notificationservice.notification.domain.model.valueobj.RecipientId;

/** {@code upTo} is the moment the client loaded the items, null when it sent none. */
public record MarkNotificationsReadCommand(RecipientId recipientId, NotificationIds ids, Instant upTo) {

    public MarkNotificationsReadCommand {
        Objects.requireNonNull(recipientId, "recipientId must not be null");
        Objects.requireNonNull(ids, "ids must not be null");
    }
}
