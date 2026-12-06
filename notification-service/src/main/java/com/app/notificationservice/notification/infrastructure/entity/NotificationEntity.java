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

import com.app.notificationservice.notification.domain.enums.NotificationType;

/**
 * One action that notified a recipient (a like, a comment, a follow, ...): the source of truth for
 * undo and deduplication. It stores ids only: the display data (usernames, captions, previews, titles) is
 * joined from the read models when it is rendered. The inbox shows its group (notification_groups), which
 * also holds the read state; group_id is set in the transaction that inserts the row.
 */
@Getter
@Setter
@Entity
@NoArgsConstructor
@AllArgsConstructor
@Table(
        name = "notifications",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_notifications_source_event_recipient",
                        columnNames = {"source_event_id", "recipient_id"}
                ),
                @UniqueConstraint(
                        name = "uk_notifications_recipient_dedup_key",
                        columnNames = {"recipient_id", "dedup_key"}
                )
        },
        indexes = {
                @Index(
                        name = "idx_notifications_recipient_created_at_id",
                        columnList = "recipient_id, created_at DESC, id DESC"
                ),
                @Index(name = "idx_notifications_post_id", columnList = "post_id"),
                @Index(name = "idx_notifications_comment_id", columnList = "comment_id"),
                @Index(name = "idx_notifications_collab_id", columnList = "collab_id"),
                @Index(name = "idx_notifications_actor_id", columnList = "actor_id"),
                @Index(name = "idx_notifications_group_id", columnList = "group_id")
        }
)
public class NotificationEntity {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "recipient_id", nullable = false, updatable = false)
    private UUID recipientId;

    @Column(name = "actor_id", nullable = false, updatable = false)
    private UUID actorId;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, updatable = false, length = 32)
    private NotificationType type;

    @Column(name = "post_id", updatable = false)
    private UUID postId;

    @Column(name = "comment_id", updatable = false)
    private UUID commentId;

    @Column(name = "collab_id", updatable = false)
    private UUID collabId;

    @Column(name = "dedup_key", nullable = false, updatable = false, length = 200)
    private String dedupKey;

    @Column(name = "source_event_id", nullable = false, updatable = false)
    private UUID sourceEventId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "group_id")
    private UUID groupId;
}
