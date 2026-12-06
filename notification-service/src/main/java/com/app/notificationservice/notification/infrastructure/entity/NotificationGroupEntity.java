package com.app.notificationservice.notification.infrastructure.entity;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import com.app.notificationservice.notification.domain.enums.NotificationCategory;
import com.app.notificationservice.notification.domain.enums.NotificationType;

/**
 * One inbox item: the notifications of the same recipient, type and group key aggregated ("alice and 3
 * others liked your post"). The aggregate columns are recomputed from the group's notifications; the
 * targets are those of the latest one. read_at NULL = unread, written by mark-read. last_pushed_at = when a
 * push of the item was last accepted by the provider, written by the push dispatcher. The partial unread
 * index lives in notification-service-prod.sql (JPA cannot express it).
 */
@Getter
@Setter
@Entity
@NoArgsConstructor
@AllArgsConstructor
@Table(
        name = "notification_groups",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_notification_groups_recipient_type_group_key",
                columnNames = {"recipient_id", "type", "group_key"}
        ),
        indexes = {
                @Index(
                        name = "idx_notification_groups_recipient_last_activity_at_id",
                        columnList = "recipient_id, last_activity_at DESC, id DESC"
                ),
                @Index(
                        name = "idx_notification_groups_recipient_category_last_activity_at_id",
                        columnList = "recipient_id, category, last_activity_at DESC, id DESC"
                )
        }
)
public class NotificationGroupEntity {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "recipient_id", nullable = false, updatable = false)
    private UUID recipientId;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, updatable = false, length = 32)
    private NotificationType type;

    @Enumerated(EnumType.STRING)
    @Column(name = "category", nullable = false, updatable = false, length = 32)
    private NotificationCategory category;

    @Column(name = "group_key", nullable = false, updatable = false, length = 100)
    private String groupKey;

    @Column(name = "post_id")
    private UUID postId;

    @Column(name = "comment_id")
    private UUID commentId;

    @Column(name = "collab_id")
    private UUID collabId;

    @Column(name = "latest_notification_id", nullable = false)
    private UUID latestNotificationId;

    @Column(name = "latest_actor_id", nullable = false)
    private UUID latestActorId;

    @Column(name = "actor_count", nullable = false)
    private int actorCount;

    @Column(name = "last_activity_at", nullable = false)
    private Instant lastActivityAt;

    @Column(name = "read_at")
    private Instant readAt;

    @Column(name = "last_pushed_at")
    private Instant lastPushedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
}
