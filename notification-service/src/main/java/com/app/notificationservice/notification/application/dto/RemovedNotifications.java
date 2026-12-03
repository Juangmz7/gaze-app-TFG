package com.app.notificationservice.notification.application.dto;

import java.util.Objects;
import java.util.Set;

import com.app.notificationservice.notification.domain.model.valueobj.NotificationGroupId;

/** How many notifications a removal deleted and the groups they belonged to (to recompute them). */
public record RemovedNotifications(int count, Set<NotificationGroupId> groupIds) {

    public RemovedNotifications {
        if (count < 0) {
            throw new IllegalArgumentException("Removed notifications count must not be negative");
        }
        groupIds = Set.copyOf(Objects.requireNonNull(groupIds, "groupIds must not be null"));
    }

    public static RemovedNotifications none() {
        return new RemovedNotifications(0, Set.of());
    }
}
