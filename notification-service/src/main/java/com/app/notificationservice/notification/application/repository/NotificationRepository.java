package com.app.notificationservice.notification.application.repository;

import com.app.notificationservice.notification.domain.model.Notification;
import com.app.notificationservice.notification.domain.model.NotificationRemoval;

public interface NotificationRepository {

    /** Inserts the notification unless one exists for the same event and recipient, or the same dedup key. */
    boolean insertIfAbsent(Notification notification);

    /** Deletes every notification matching the criteria, read or not; returns how many were deleted. */
    int remove(NotificationRemoval removal);
}
