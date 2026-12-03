package com.app.notificationservice.push.infrastructure.repository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.app.notificationservice.push.infrastructure.entity.PushDeliveryEntity;

/**
 * Dispatcher-side operations run in their own short transaction (REQUIRES_NEW), as in
 * OutboxEventRepository: the claim is committed before the provider is called, and the outcome is
 * recorded afterwards. Only the enqueue joins the caller's transaction (MANDATORY): it is written
 * with the notification.
 */
public interface PushDeliveryJpaRepository extends JpaRepository<PushDeliveryEntity, UUID> {

    @Modifying
    @Transactional(propagation = Propagation.MANDATORY)
    @Query(value = """
            INSERT INTO push_deliveries (id, notification_id, device_id, status, attempts, last_error, locked_at,
                                         next_attempt_at, created_at, sent_at)
            SELECT gen_random_uuid(), notification.id, device.id, 'PENDING', 0, NULL, NULL, now(), now(), NULL
              FROM notifications notification
              JOIN user_devices device ON device.user_id = notification.recipient_id AND device.active = true
             WHERE notification.id = :notificationId
            ON CONFLICT (notification_id, device_id) DO NOTHING
            """, nativeQuery = true)
    int enqueueForActiveDevices(@Param("notificationId") UUID notificationId);

    /**
     * Atomically claims the next due PENDING delivery, or a PROCESSING one whose lease expired (its
     * dispatcher died mid-send). SKIP LOCKED lets several instances claim concurrently without ever
     * getting the same row.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @Query(value = """
            UPDATE push_deliveries
               SET status = 'PROCESSING', locked_at = now(), attempts = attempts + 1
             WHERE id = (SELECT id FROM push_deliveries
                          WHERE (status = 'PENDING' AND next_attempt_at <= now())
                             OR (status = 'PROCESSING' AND locked_at < :lockedBefore)
                          ORDER BY next_attempt_at
                          LIMIT 1
                          FOR UPDATE SKIP LOCKED)
            RETURNING *
            """, nativeQuery = true)
    Optional<PushDeliveryEntity> claimNextDue(@Param("lockedBefore") Instant lockedBefore);

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @Query(value = """
            UPDATE push_deliveries
               SET status = 'PROCESSING', locked_at = now(), attempts = attempts + 1
             WHERE id = (SELECT id FROM push_deliveries
                          WHERE notification_id = :notificationId
                            AND status = 'PENDING'
                            AND next_attempt_at <= now()
                          ORDER BY created_at
                          LIMIT 1
                          FOR UPDATE SKIP LOCKED)
            RETURNING *
            """, nativeQuery = true)
    Optional<PushDeliveryEntity> claimNextPending(@Param("notificationId") UUID notificationId);

    /**
     * The re-check before sending: LEFT JOINs, so a deleted notification or device reads as null columns.
     * The badge counts unread inbox items (notification_groups), not individual notifications.
     */
    @Transactional(readOnly = true)
    @Query(value = """
            SELECT delivery.id AS deliveryId,
                   notification.id AS notificationId,
                   notification.type AS type,
                   notification.recipient_id AS recipientId,
                   notification.actor_id AS actorId,
                   notification.post_id AS postId,
                   notification.comment_id AS commentId,
                   notification.collab_id AS collabId,
                   actor.username AS actorUsername,
                   comment.preview AS commentPreview,
                   collab.title AS collabTitle,
                   (SELECT COUNT(*) FROM notification_groups unread
                     WHERE unread.recipient_id = notification.recipient_id AND unread.read_at IS NULL) AS unreadCount,
                   device.id AS deviceId,
                   device.user_id AS deviceUserId,
                   device.token AS token,
                   device.platform AS platform,
                   device.active AS deviceActive
              FROM push_deliveries delivery
              LEFT JOIN notifications notification ON notification.id = delivery.notification_id
              LEFT JOIN user_devices device ON device.id = delivery.device_id
              LEFT JOIN users actor ON actor.user_id = notification.actor_id
              LEFT JOIN comments comment ON comment.comment_id = notification.comment_id
              LEFT JOIN collabs collab ON collab.collab_id = notification.collab_id
             WHERE delivery.id = :deliveryId
            """, nativeQuery = true)
    Optional<PushDeliveryViewProjection> findView(@Param("deliveryId") UUID deliveryId);

    @Modifying
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @Query(value = """
            UPDATE push_deliveries
               SET status = 'SENT', sent_at = now(), locked_at = NULL, last_error = NULL
             WHERE id = :id
            """, nativeQuery = true)
    int markSent(@Param("id") UUID id);

    /**
     * Releases a claim with a final status (FAILED, SKIPPED). Only the current claim may release the row:
     * every claim increments attempts, so a dispatcher whose lease expired matches nothing (returns 0).
     */
    @Modifying
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @Query(value = """
            UPDATE push_deliveries
               SET status = :status, last_error = :lastError, locked_at = NULL
             WHERE id = :id AND status = 'PROCESSING' AND attempts = :attempts
            """, nativeQuery = true)
    int release(@Param("id") UUID id,
                @Param("attempts") int attempts,
                @Param("status") String status,
                @Param("lastError") String lastError);

    /** Releases a claim back to PENDING until {@code nextAttemptAt}, with the same guard as {@link #release}. */
    @Modifying
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @Query(value = """
            UPDATE push_deliveries
               SET status = 'PENDING', next_attempt_at = :nextAttemptAt, last_error = :lastError, locked_at = NULL
             WHERE id = :id AND status = 'PROCESSING' AND attempts = :attempts
            """, nativeQuery = true)
    int releaseForRetry(@Param("id") UUID id,
                        @Param("attempts") int attempts,
                        @Param("nextAttemptAt") Instant nextAttemptAt,
                        @Param("lastError") String lastError);

    @Modifying
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @Query(value = """
            DELETE FROM push_deliveries
             WHERE id IN (SELECT id FROM push_deliveries
                           WHERE status IN ('SENT', 'FAILED', 'SKIPPED')
                             AND created_at < :createdBefore
                           LIMIT :limit)
            """, nativeQuery = true)
    int deleteFinishedBefore(@Param("createdBefore") Instant createdBefore, @Param("limit") int limit);

    interface PushDeliveryViewProjection {
        UUID getDeliveryId();

        UUID getNotificationId();

        String getType();

        UUID getRecipientId();

        UUID getActorId();

        UUID getPostId();

        UUID getCommentId();

        UUID getCollabId();

        String getActorUsername();

        String getCommentPreview();

        String getCollabTitle();

        Long getUnreadCount();

        UUID getDeviceId();

        UUID getDeviceUserId();

        String getToken();

        String getPlatform();

        Boolean getDeviceActive();
    }
}
