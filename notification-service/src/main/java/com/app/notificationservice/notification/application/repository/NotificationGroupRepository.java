package com.app.notificationservice.notification.application.repository;

import java.util.Set;

import com.app.notificationservice.notification.domain.model.Notification;
import com.app.notificationservice.notification.domain.model.valueobj.NotificationGroupId;

/**
 * The inbox projection (notification_groups). Its aggregate (latest notification and actor, distinct
 * actors, last activity) is always recomputed from the notifications of the group, never incremented,
 * so undo, duplicates and concurrent consumers cannot make it drift.
 */
public interface NotificationGroupRepository {

    /**
     * Inserts the notification's group, or locks the existing one (INSERT ... ON CONFLICT DO UPDATE), and
     * returns its id. The lock is held until the transaction ends.
     */
    NotificationGroupId upsertFor(Notification notification);

    /**
     * Recomputes a group the caller already locked with {@link #upsertFor} and marks it unread: a new
     * activity reopens the item and moves it to the top.
     */
    void recomputeAfterNewActivity(NotificationGroupId groupId);

    /**
     * Locks the groups, recomputes them from their remaining notifications keeping their read state, and
     * deletes the ones left empty; returns how many were deleted.
     */
    int recomputeAfterRemoval(Set<NotificationGroupId> groupIds);
}
