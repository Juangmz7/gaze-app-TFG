package com.app.notificationservice.notification.infrastructure.repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.app.notificationservice.notification.infrastructure.entity.NotificationGroupEntity;

/**
 * Every write joins the caller's transaction (MANDATORY): a group is only consistent with the
 * notifications written or deleted in that same transaction. Each step is its own statement on purpose:
 * under READ COMMITTED a statement sees what was committed before it started, so recomputing after the
 * group row is locked reads every notification of the transactions that held the lock before.
 */
public interface NotificationGroupJpaRepository extends JpaRepository<NotificationGroupEntity, UUID> {

    /**
     * Inserts the group with the notification as its only member, or takes the row lock of the existing
     * group (the update changes nothing); the recompute that follows writes the real aggregate.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    @Query(value = """
            INSERT INTO notification_groups (id, recipient_id, type, category, group_key, post_id, comment_id,
                                             collab_id, latest_notification_id, latest_actor_id, actor_count,
                                             last_activity_at, read_at, created_at)
            VALUES (:id, :recipientId, :type, :category, :groupKey, CAST(:postId AS UUID), CAST(:commentId AS UUID),
                    CAST(:collabId AS UUID), :notificationId, :actorId, 1, :occurredAt, NULL, now())
            ON CONFLICT (recipient_id, type, group_key) DO UPDATE
               SET latest_notification_id = notification_groups.latest_notification_id
            RETURNING id
            """, nativeQuery = true)
    UUID upsert(@Param("id") UUID id,
                @Param("recipientId") UUID recipientId,
                @Param("type") String type,
                @Param("category") String category,
                @Param("groupKey") String groupKey,
                @Param("postId") UUID postId,
                @Param("commentId") UUID commentId,
                @Param("collabId") UUID collabId,
                @Param("notificationId") UUID notificationId,
                @Param("actorId") UUID actorId,
                @Param("occurredAt") Instant occurredAt);

    /** Locks the groups in id order, so two removals touching the same groups cannot deadlock. */
    @Transactional(propagation = Propagation.MANDATORY)
    @Query(value = """
            SELECT id FROM notification_groups
             WHERE id = ANY(CAST(:groupIds AS UUID[]))
             ORDER BY id
               FOR UPDATE
            """, nativeQuery = true)
    List<UUID> lockAll(@Param("groupIds") UUID[] groupIds);

    /**
     * Rewrites the aggregate of every group that still has notifications: the latest one (created_at, then
     * id) gives the actor and the targets, the actors are counted once, the last activity is the newest
     * created_at (a late event never moves it forward wrongly). reopen = a new activity marks it unread.
     */
    @Modifying
    @Transactional(propagation = Propagation.MANDATORY)
    @Query(value = """
            UPDATE notification_groups grp
               SET latest_notification_id = latest.id,
                   latest_actor_id = latest.actor_id,
                   post_id = latest.post_id,
                   comment_id = latest.comment_id,
                   collab_id = latest.collab_id,
                   actor_count = activity.actor_count,
                   last_activity_at = activity.last_activity_at,
                   read_at = CASE WHEN :reopen THEN NULL ELSE grp.read_at END
              FROM (SELECT DISTINCT ON (member.group_id)
                           member.group_id, member.id, member.actor_id, member.post_id, member.comment_id,
                           member.collab_id
                      FROM notifications member
                     WHERE member.group_id = ANY(CAST(:groupIds AS UUID[]))
                     ORDER BY member.group_id, member.created_at DESC, member.id DESC) latest
              JOIN (SELECT member.group_id,
                           COUNT(DISTINCT member.actor_id) AS actor_count,
                           MAX(member.created_at) AS last_activity_at
                      FROM notifications member
                     WHERE member.group_id = ANY(CAST(:groupIds AS UUID[]))
                     GROUP BY member.group_id) activity ON activity.group_id = latest.group_id
             WHERE grp.id = latest.group_id
            """, nativeQuery = true)
    int recompute(@Param("groupIds") UUID[] groupIds, @Param("reopen") boolean reopen);

    @Modifying
    @Transactional(propagation = Propagation.MANDATORY)
    @Query(value = """
            DELETE FROM notification_groups grp
             WHERE grp.id = ANY(CAST(:groupIds AS UUID[]))
               AND NOT EXISTS (SELECT 1 FROM notifications member WHERE member.group_id = grp.id)
            """, nativeQuery = true)
    int deleteEmpty(@Param("groupIds") UUID[] groupIds);
}
