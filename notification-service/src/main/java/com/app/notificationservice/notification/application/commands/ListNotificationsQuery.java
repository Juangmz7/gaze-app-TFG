package com.app.notificationservice.notification.application.commands;

import java.util.Objects;

import com.app.notificationservice.notification.domain.enums.NotificationFilter;
import com.app.notificationservice.notification.domain.model.valueobj.RecipientId;
import com.app.notificationservice.shared.domain.model.pagination.KeysetPosition;
import com.app.notificationservice.shared.domain.model.pagination.PageLimit;

/** {@code after} is null for the first page. */
public record ListNotificationsQuery(
        RecipientId recipientId,
        NotificationFilter filter,
        KeysetPosition after,
        PageLimit limit
) {

    public ListNotificationsQuery {
        Objects.requireNonNull(recipientId, "recipientId must not be null");
        Objects.requireNonNull(filter, "filter must not be null");
        Objects.requireNonNull(limit, "limit must not be null");
    }
}
