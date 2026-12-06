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
 * recorded afterwards. Only the scheduling joins the caller's transaction (MANDATORY): it is written
 * with the activity, while the group row is locked, which serializes the scheduling of one group. Every
 * instant is a parameter (the service clock), never the database's now().
 */
public interface PushDeliveryJpaRepository extends JpaRepository<PushDeliveryEntity, UUID> {

    /** The push side of a group (idx_push_deliveries_group_unfinished for the two lookups). */
    @Transactional(propagation = Propagation.MANDATORY)
    @Query(value = """
            SELECT grp.type AS type,
                   grp.last_pushed_at AS lastPushedAt,
                   EXISTS (SELECT 1 FROM push_deliveries delivery
                            WHERE delivery.group_id = grp.id AND delivery.status = 'PROCESSING') AS deliveryInFlight,
                   (SELECT MIN(delivery.first_pending_at) FROM push_deliveries delivery
                     WHERE delivery.group_id = grp.id AND delivery.status = 'PENDING') AS pendingSince
              FROM notification_groups grp
             WHERE grp.id = :groupId
            """, nativeQuery = true)
    Optional<PushGroupStatusProjection> findGroupStatus(@Param("groupId") UUID groupId);

    /**
     * Moves the PENDING deliveries of the group to the new due time, except a retry waiting for its back-off
     * (attempts > 0) or a delivery already due: those keep theirs. first_pending_at never changes.
     */
    @Modifying
    @Transactional(propagation = Propagation.MANDATORY)
    @Query(value = """
            UPDATE push_deliveries
               SET next_attempt_at = :dueAt
             WHERE group_id = :groupId
               AND status = 'PENDING'
               AND attempts = 0
               AND next_attempt_at > :now
            """, nativeQuery = true)
    int reschedulePending(@Param("groupId") UUID groupId,
                          @Param("dueAt") Instant dueAt,
                          @Param("now") Instant now);

    /**
     * A PENDING delivery for every active device of the group's recipient that has none. The caller holds the
     * group's lock, so concurrent activity on the group never races here; ON CONFLICT DO NOTHING (no target,
     * so any unique index counts) covers a retry put back to PENDING meanwhile
     * (uk_push_deliveries_group_device_pending).
     */
    @Modifying
    @Transactional(propagation = Propagation.MANDATORY)
    @Query(value = """
            INSERT INTO push_deliveries (id, group_id, device_id, status, attempts, last_error, locked_at,
                                         next_attempt_at, first_pending_at, created_at, sent_at)
            SELECT gen_random_uuid(), grp.id, device.id, 'PENDING', 0, NULL, NULL, :dueAt, :firstPendingAt, :now,
                   NULL
              FROM notification_groups grp
              JOIN user_devices device ON device.user_id = grp.recipient_id AND device.active = true
             WHERE grp.id = :groupId
               AND NOT EXISTS (SELECT 1 FROM push_deliveries pending
                                WHERE pending.group_id = grp.id
                                  AND pending.device_id = device.id
                                  AND pending.status = 'PENDING')
            ON CONFLICT DO NOTHING
            """, nativeQuery = true)
    int insertPendingForActiveDevices(@Param("groupId") UUID groupId,
                                      @Param("firstPendingAt") Instant firstPendingAt,
                                      @Param("dueAt") Instant dueAt,
                                      @Param("now") Instant now);

    /**
     * Atomically claims the next due PENDING delivery, or a PROCESSING one whose lease expired (its
     * dispatcher died mid-send). SKIP LOCKED lets several instances claim concurrently without ever
     * getting the same row.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @Query(value = """
            UPDATE push_deliveries
               SET status = 'PROCESSING', locked_at = :now, attempts = attempts + 1
             WHERE id = (SELECT id FROM push_deliveries
                          WHERE (status = 'PENDING' AND next_attempt_at <= :now)
                             OR (status = 'PROCESSING' AND locked_at < :lockedBefore)
                          ORDER BY next_attempt_at
                          LIMIT 1
                          FOR UPDATE SKIP LOCKED)
            RETURNING *
            """, nativeQuery = true)
    Optional<PushDeliveryEntity> claimNextDue(@Param("now") Instant now, @Param("lockedBefore") Instant lockedBefore);

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @Query(value = """
            UPDATE push_deliveries
               SET status = 'PROCESSING', locked_at = :now, attempts = attempts + 1
             WHERE id = (SELECT id FROM push_deliveries
                          WHERE group_id = :groupId
                            AND status = 'PENDING'
                            AND next_attempt_at <= :now
                          ORDER BY next_attempt_at
                          LIMIT 1
                          FOR UPDATE SKIP LOCKED)
            RETURNING *
            """, nativeQuery = true)
    Optional<PushDeliveryEntity> claimNextPending(@Param("groupId") UUID groupId, @Param("now") Instant now);

    /**
     * The re-check before sending, rendered from the group as it is now: LEFT JOINs, so a deleted group or
     * device reads as null columns. A DELETED actor reads like an unknown one, as in the inbox. The other
     * actor (latest distinct one after the latest actor) is only looked up for a group of two actors. The
     * badge counts unread inbox items (notification_groups).
     */
    @Transactional(readOnly = true)
    @Query(value = """
            SELECT delivery.id AS deliveryId,
                   grp.id AS groupId,
                   grp.type AS type,
                   grp.recipient_id AS recipientId,
                   grp.latest_actor_id AS actorId,
                   grp.actor_count AS actorCount,
                   CASE WHEN actor.account_status = 'DELETED' THEN NULL ELSE actor.username END AS actorUsername,
                   CASE WHEN grp.actor_count = 2 THEN
                       (SELECT CASE WHEN other.account_status = 'DELETED' THEN NULL ELSE other.username END
                          FROM notifications member
                          LEFT JOIN users other ON other.user_id = member.actor_id
                         WHERE member.group_id = grp.id AND member.actor_id <> grp.latest_actor_id
                         ORDER BY member.created_at DESC, member.id DESC
                         LIMIT 1)
                   END AS otherActorUsername,
                   grp.post_id AS postId,
                   grp.comment_id AS commentId,
                   grp.collab_id AS collabId,
                   comment.preview AS commentPreview,
                   collab.title AS collabTitle,
                   grp.last_activity_at AS lastActivityAt,
                   grp.read_at AS readAt,
                   delivery.first_pending_at AS firstPendingAt,
                   (SELECT COUNT(*) FROM notification_groups unread
                     WHERE unread.recipient_id = grp.recipient_id AND unread.read_at IS NULL) AS unreadCount,
                   device.id AS deviceId,
                   device.user_id AS deviceUserId,
                   device.token AS token,
                   device.platform AS platform,
                   device.active AS deviceActive
              FROM push_deliveries delivery
              LEFT JOIN notification_groups grp ON grp.id = delivery.group_id
              LEFT JOIN user_devices device ON device.id = delivery.device_id
              LEFT JOIN users actor ON actor.user_id = grp.latest_actor_id
              LEFT JOIN comments comment ON comment.comment_id = grp.comment_id
              LEFT JOIN collabs collab ON collab.collab_id = grp.collab_id
             WHERE delivery.id = :deliveryId
            """, nativeQuery = true)
    Optional<PushDeliveryViewProjection> findView(@Param("deliveryId") UUID deliveryId);

    /** SENT, and the group's last push (one statement; never moved backwards by a slower device). */
    @Modifying
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @Query(value = """
            WITH sent AS (
                UPDATE push_deliveries
                   SET status = 'SENT', sent_at = :sentAt, locked_at = NULL, last_error = NULL
                 WHERE id = :id
                RETURNING group_id
            )
            UPDATE notification_groups grp
               SET last_pushed_at = :sentAt
              FROM sent
             WHERE grp.id = sent.group_id
               AND (grp.last_pushed_at IS NULL OR grp.last_pushed_at < :sentAt)
            """, nativeQuery = true)
    int markSent(@Param("id") UUID id, @Param("sentAt") Instant sentAt);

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

    /**
     * Releases a claim back to PENDING until {@code nextAttemptAt}, with the same guard as {@link #release},
     * unless new activity already gave the device a PENDING delivery of the group while this one was sent
     * (only one PENDING row per group and device may exist).
     */
    @Modifying
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @Query(value = """
            UPDATE push_deliveries delivery
               SET status = 'PENDING', next_attempt_at = :nextAttemptAt, last_error = :lastError, locked_at = NULL
             WHERE delivery.id = :id AND delivery.status = 'PROCESSING' AND delivery.attempts = :attempts
               AND NOT EXISTS (SELECT 1 FROM push_deliveries sibling
                                WHERE sibling.group_id = delivery.group_id
                                  AND sibling.device_id = delivery.device_id
                                  AND sibling.status = 'PENDING')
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

    interface PushGroupStatusProjection {
        String getType();

        Instant getLastPushedAt();

        Boolean getDeliveryInFlight();

        Instant getPendingSince();
    }

    interface PushDeliveryViewProjection {
        UUID getDeliveryId();

        UUID getGroupId();

        String getType();

        UUID getRecipientId();

        UUID getActorId();

        Integer getActorCount();

        String getActorUsername();

        String getOtherActorUsername();

        UUID getPostId();

        UUID getCommentId();

        UUID getCollabId();

        String getCommentPreview();

        String getCollabTitle();

        Instant getLastActivityAt();

        Instant getReadAt();

        Instant getFirstPendingAt();

        Long getUnreadCount();

        UUID getDeviceId();

        UUID getDeviceUserId();

        String getToken();

        String getPlatform();

        Boolean getDeviceActive();
    }
}
