package com.app.notificationservice.notification.application.repository;

import com.app.notificationservice.notification.application.dto.RemovedNotifications;
import com.app.notificationservice.notification.domain.model.Notification;
import com.app.notificationservice.notification.domain.model.NotificationRemoval;
import com.app.notificationservice.notification.domain.model.valueobj.NotificationGroupId;
import com.app.notificationservice.notification.domain.model.valueobj.NotificationId;

public interface NotificationRepository {

    /** Inserts the notification unless one exists for the same event and recipient, or the same dedup key. */
    boolean insertIfAbsent(Notification notification);

    /** Links an inserted notification to its inbox group (same transaction as the insert). */
    void assignGroup(NotificationId notificationId, NotificationGroupId groupId);

    /**
     * Deletes every notification matching the criteria, read or not, in one statement; returns how many
     * were deleted and the groups they belonged to, which the caller must recompute in the same transaction.
     */
    RemovedNotifications remove(NotificationRemoval removal);
}
