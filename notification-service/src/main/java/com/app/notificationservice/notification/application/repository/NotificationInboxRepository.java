package com.app.notificationservice.notification.application.repository;

import java.util.List;
import java.util.Optional;

import com.app.notificationservice.notification.application.dto.NotificationView;
import com.app.notificationservice.notification.domain.enums.NotificationFilter;
import com.app.notificationservice.notification.domain.model.valueobj.NotificationGroupId;
import com.app.notificationservice.notification.domain.model.valueobj.RecipientId;
import com.app.notificationservice.shared.domain.model.pagination.KeysetPosition;

/**
 * The read side of the inbox (notification_groups of one recipient). Every method is one SQL statement:
 * the display data comes from the read models in the same query, never one query per item.
 */
public interface NotificationInboxRepository {

    /**
     * Up to {@code fetchSize} items of the recipient matching the filter, ordered by
     * {@code (last_activity_at DESC, id DESC)} and strictly after {@code after} (null = first page).
     */
    List<NotificationView> findPage(RecipientId recipientId, NotificationFilter filter, KeysetPosition after,
                                    int fetchSize);

    /** The item when it belongs to the recipient; empty for an unknown id or another user's item. */
    Optional<NotificationView> findItem(RecipientId recipientId, NotificationGroupId notificationId);

    /** Unread items of the recipient, every category (the tab badge). */
    long countUnread(RecipientId recipientId);
}
