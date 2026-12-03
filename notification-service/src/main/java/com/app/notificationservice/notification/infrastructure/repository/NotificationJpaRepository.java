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

import com.app.notificationservice.notification.infrastructure.entity.NotificationEntity;

/**
 * The deletes return the group_id of every deleted row (DELETE ... RETURNING): the caller recomputes
 * those groups in the same transaction, so they join it (MANDATORY) instead of committing on their own.
 */
public interface NotificationJpaRepository extends JpaRepository<NotificationEntity, UUID> {

    /** No conflict target: both unique keys (event + recipient, recipient + dedup key) make it a no-op. */
    @Modifying
    @Query(value = """
            INSERT INTO notifications (id, recipient_id, actor_id, type, post_id, comment_id, collab_id, dedup_key,
                                       source_event_id, created_at, group_id)
            VALUES (:id, :recipientId, :actorId, :type, CAST(:postId AS UUID), CAST(:commentId AS UUID),
                    CAST(:collabId AS UUID), :dedupKey, :sourceEventId, :createdAt, NULL)
            ON CONFLICT DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(@Param("id") UUID id,
                       @Param("recipientId") UUID recipientId,
                       @Param("actorId") UUID actorId,
                       @Param("type") String type,
                       @Param("postId") UUID postId,
                       @Param("commentId") UUID commentId,
                       @Param("collabId") UUID collabId,
                       @Param("dedupKey") String dedupKey,
                       @Param("sourceEventId") UUID sourceEventId,
                       @Param("createdAt") Instant createdAt);

    @Modifying
    @Transactional(propagation = Propagation.MANDATORY)
    @Query(value = "UPDATE notifications SET group_id = :groupId WHERE id = :id", nativeQuery = true)
    int assignGroup(@Param("id") UUID id, @Param("groupId") UUID groupId);

    @Transactional(propagation = Propagation.MANDATORY)
    @Query(value = """
            DELETE FROM notifications WHERE type = :type AND actor_id = :actorId AND post_id = :postId
            RETURNING group_id
            """, nativeQuery = true)
    List<UUID> deleteByTypeAndActorAndPost(@Param("type") String type,
                                           @Param("actorId") UUID actorId,
                                           @Param("postId") UUID postId);

    @Transactional(propagation = Propagation.MANDATORY)
    @Query(value = """
            DELETE FROM notifications WHERE type = :type AND actor_id = :actorId AND comment_id = :commentId
            RETURNING group_id
            """, nativeQuery = true)
    List<UUID> deleteByTypeAndActorAndComment(@Param("type") String type,
                                              @Param("actorId") UUID actorId,
                                              @Param("commentId") UUID commentId);

    @Transactional(propagation = Propagation.MANDATORY)
    @Query(value = """
            DELETE FROM notifications WHERE type = :type AND actor_id = :actorId AND collab_id = :collabId
            RETURNING group_id
            """, nativeQuery = true)
    List<UUID> deleteByTypeAndActorAndCollab(@Param("type") String type,
                                             @Param("actorId") UUID actorId,
                                             @Param("collabId") UUID collabId);

    @Transactional(propagation = Propagation.MANDATORY)
    @Query(value = """
            DELETE FROM notifications WHERE type = :type AND actor_id = :actorId AND recipient_id = :recipientId
            RETURNING group_id
            """, nativeQuery = true)
    List<UUID> deleteByTypeAndActorAndRecipient(@Param("type") String type,
                                                @Param("actorId") UUID actorId,
                                                @Param("recipientId") UUID recipientId);

    @Transactional(propagation = Propagation.MANDATORY)
    @Query(value = "DELETE FROM notifications WHERE post_id = :postId RETURNING group_id", nativeQuery = true)
    List<UUID> deleteByPost(@Param("postId") UUID postId);

    /** The comment's own notifications, plus the reply notifications of the replies to it. */
    @Transactional(propagation = Propagation.MANDATORY)
    @Query(value = """
            DELETE FROM notifications
             WHERE comment_id = :commentId
                OR (type = :replyType
                    AND comment_id IN (SELECT reply.comment_id FROM comments reply WHERE reply.reply_to = :commentId))
            RETURNING group_id
            """, nativeQuery = true)
    List<UUID> deleteByCommentAndReplies(@Param("commentId") UUID commentId, @Param("replyType") String replyType);

    @Transactional(propagation = Propagation.MANDATORY)
    @Query(value = "DELETE FROM notifications WHERE collab_id = :collabId RETURNING group_id", nativeQuery = true)
    List<UUID> deleteByCollab(@Param("collabId") UUID collabId);

    @Transactional(propagation = Propagation.MANDATORY)
    @Query(value = """
            DELETE FROM notifications WHERE recipient_id = :userId OR actor_id = :userId
            RETURNING group_id
            """, nativeQuery = true)
    List<UUID> deleteByUser(@Param("userId") UUID userId);

    @Transactional(propagation = Propagation.MANDATORY)
    @Query(value = """
            DELETE FROM notifications
             WHERE (recipient_id = :userId AND actor_id = :otherUserId)
                OR (recipient_id = :otherUserId AND actor_id = :userId)
            RETURNING group_id
            """, nativeQuery = true)
    List<UUID> deleteBetweenUsers(@Param("userId") UUID userId, @Param("otherUserId") UUID otherUserId);
}
