package com.app.notificationservice.notification.infrastructure.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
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
 *
 * <p>The inbox reads (task 72) are one statement each: the items of a page with their display data joined
 * from the read models (LEFT JOINs, so a missing row reads as null columns), keyset on
 * {@code (last_activity_at, id)} with a separate first-page query, never OFFSET.</p>
 */
public interface NotificationGroupJpaRepository extends JpaRepository<NotificationGroupEntity, UUID> {

    /**
     * An inbox item and its display data. A DELETED actor reads like a missing one (no username, no
     * picture): only a late event can leave one as the latest actor after the user-deleted cleanup.
     */
    String INBOX_ITEM_SELECT = """
            SELECT grp.id AS id,
                   grp.type AS type,
                   grp.last_activity_at AS lastActivityAt,
                   grp.read_at AS readAt,
                   grp.latest_actor_id AS actorId,
                   CASE WHEN actor.account_status = 'DELETED' THEN NULL ELSE actor.username END AS actorUsername,
                   CASE WHEN actor.account_status = 'DELETED' THEN NULL ELSE actor.picture_url END
                       AS actorPictureUrl,
                   grp.actor_count AS actorCount,
                   grp.post_id AS postId,
                   post.caption AS postCaption,
                   post.cover_thumbnail_url AS postCoverThumbnailUrl,
                   grp.comment_id AS commentId,
                   comment.preview AS commentPreview,
                   grp.collab_id AS collabId,
                   collab.title AS collabTitle
              FROM notification_groups grp
              LEFT JOIN users actor ON actor.user_id = grp.latest_actor_id
              LEFT JOIN posts post ON post.post_id = grp.post_id
              LEFT JOIN comments comment ON comment.comment_id = grp.comment_id
              LEFT JOIN collabs collab ON collab.collab_id = grp.collab_id
            """;

    String INBOX_ORDER = """
             ORDER BY grp.last_activity_at DESC, grp.id DESC
             LIMIT :limit
            """;

    /** First inbox page, every category (idx_notification_groups_recipient_last_activity_at_id). */
    @Transactional(readOnly = true)
    @Query(value = INBOX_ITEM_SELECT + """
             WHERE grp.recipient_id = :recipientId
            """ + INBOX_ORDER, nativeQuery = true)
    List<NotificationInboxItemProjection> findInboxFirstPage(@Param("recipientId") UUID recipientId,
                                                             @Param("limit") int limit);

    /** The inbox page after the cursor, every category. */
    @Transactional(readOnly = true)
    @Query(value = INBOX_ITEM_SELECT + """
             WHERE grp.recipient_id = :recipientId
               AND (grp.last_activity_at, grp.id) < (:sortedAt, :id)
            """ + INBOX_ORDER, nativeQuery = true)
    List<NotificationInboxItemProjection> findInboxPageAfter(@Param("recipientId") UUID recipientId,
                                                             @Param("sortedAt") Instant sortedAt,
                                                             @Param("id") UUID id,
                                                             @Param("limit") int limit);

    /** First inbox page of one category (idx_notification_groups_recipient_category_last_activity_at_id). */
    @Transactional(readOnly = true)
    @Query(value = INBOX_ITEM_SELECT + """
             WHERE grp.recipient_id = :recipientId
               AND grp.category = :category
            """ + INBOX_ORDER, nativeQuery = true)
    List<NotificationInboxItemProjection> findInboxFirstPageByCategory(@Param("recipientId") UUID recipientId,
                                                                       @Param("category") String category,
                                                                       @Param("limit") int limit);

    /** The inbox page of one category after the cursor. */
    @Transactional(readOnly = true)
    @Query(value = INBOX_ITEM_SELECT + """
             WHERE grp.recipient_id = :recipientId
               AND grp.category = :category
               AND (grp.last_activity_at, grp.id) < (:sortedAt, :id)
            """ + INBOX_ORDER, nativeQuery = true)
    List<NotificationInboxItemProjection> findInboxPageAfterByCategory(@Param("recipientId") UUID recipientId,
                                                                       @Param("category") String category,
                                                                       @Param("sortedAt") Instant sortedAt,
                                                                       @Param("id") UUID id,
                                                                       @Param("limit") int limit);

    /** One item, only when it belongs to the recipient. */
    @Transactional(readOnly = true)
    @Query(value = INBOX_ITEM_SELECT + """
             WHERE grp.id = :id
               AND grp.recipient_id = :recipientId
            """, nativeQuery = true)
    Optional<NotificationInboxItemProjection> findInboxItem(@Param("recipientId") UUID recipientId,
                                                            @Param("id") UUID id);

    /** Unread items of the recipient (partial index idx_notification_groups_recipient_unread). */
    @Transactional(readOnly = true)
    @Query(value = """
            SELECT COUNT(*) FROM notification_groups
             WHERE recipient_id = :recipientId AND read_at IS NULL
            """, nativeQuery = true)
    long countUnread(@Param("recipientId") UUID recipientId);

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

    /**
     * Marks read the caller's unread items among the ids that had no activity after upTo; ids of other users
     * and unknown ids match nothing. The subquery locks the rows in id order, like {@link #lockAll}, so it
     * cannot deadlock with a removal locking the same groups; a row a concurrent new activity changed is
     * re-checked against the conditions once its lock is released (it then stays unread), so the outer
     * WHERE repeats them for the row version it updates.
     */
    @Modifying
    @Transactional(propagation = Propagation.MANDATORY)
    @Query(value = """
            UPDATE notification_groups grp
               SET read_at = :readAt
             WHERE grp.id IN (SELECT candidate.id
                                FROM notification_groups candidate
                               WHERE candidate.recipient_id = :recipientId
                                 AND candidate.id = ANY(CAST(:groupIds AS UUID[]))
                                 AND candidate.read_at IS NULL
                                 AND candidate.last_activity_at <= :upTo
                               ORDER BY candidate.id
                                 FOR UPDATE)
               AND grp.recipient_id = :recipientId
               AND grp.read_at IS NULL
               AND grp.last_activity_at <= :upTo
            """, nativeQuery = true)
    int markRead(@Param("recipientId") UUID recipientId,
                 @Param("groupIds") UUID[] groupIds,
                 @Param("upTo") Instant upTo,
                 @Param("readAt") Instant readAt);

    interface NotificationInboxItemProjection {
        UUID getId();

        String getType();

        Instant getLastActivityAt();

        Instant getReadAt();

        UUID getActorId();

        String getActorUsername();

        String getActorPictureUrl();

        Integer getActorCount();

        UUID getPostId();

        String getPostCaption();

        String getPostCoverThumbnailUrl();

        UUID getCommentId();

        String getCommentPreview();

        UUID getCollabId();

        String getCollabTitle();
    }
}
