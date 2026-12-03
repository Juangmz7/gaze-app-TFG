package com.app.notificationservice.notification.infrastructure.repository;

import java.time.Instant;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.app.notificationservice.notification.infrastructure.entity.NotificationEntity;

public interface NotificationJpaRepository extends JpaRepository<NotificationEntity, UUID> {

    /** No conflict target: both unique keys (event + recipient, recipient + dedup key) make it a no-op. */
    @Modifying
    @Query(value = """
            INSERT INTO notifications (id, recipient_id, actor_id, type, post_id, comment_id, collab_id, dedup_key,
                                       source_event_id, created_at, read_at)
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
    @Query(value = "DELETE FROM notifications WHERE type = :type AND actor_id = :actorId AND post_id = :postId",
            nativeQuery = true)
    int deleteByTypeAndActorAndPost(@Param("type") String type,
                                    @Param("actorId") UUID actorId,
                                    @Param("postId") UUID postId);

    @Modifying
    @Query(value = "DELETE FROM notifications WHERE type = :type AND actor_id = :actorId AND comment_id = :commentId",
            nativeQuery = true)
    int deleteByTypeAndActorAndComment(@Param("type") String type,
                                       @Param("actorId") UUID actorId,
                                       @Param("commentId") UUID commentId);

    @Modifying
    @Query(value = "DELETE FROM notifications WHERE type = :type AND actor_id = :actorId AND collab_id = :collabId",
            nativeQuery = true)
    int deleteByTypeAndActorAndCollab(@Param("type") String type,
                                      @Param("actorId") UUID actorId,
                                      @Param("collabId") UUID collabId);

    @Modifying
    @Query(value = """
            DELETE FROM notifications WHERE type = :type AND actor_id = :actorId AND recipient_id = :recipientId
            """, nativeQuery = true)
    int deleteByTypeAndActorAndRecipient(@Param("type") String type,
                                         @Param("actorId") UUID actorId,
                                         @Param("recipientId") UUID recipientId);

    @Modifying
    @Query(value = "DELETE FROM notifications WHERE post_id = :postId", nativeQuery = true)
    int deleteByPost(@Param("postId") UUID postId);

    /** The comment's own notifications, plus the reply notifications of the replies to it. */
    @Modifying
    @Query(value = """
            DELETE FROM notifications
             WHERE comment_id = :commentId
                OR (type = :replyType
                    AND comment_id IN (SELECT reply.comment_id FROM comments reply WHERE reply.reply_to = :commentId))
            """, nativeQuery = true)
    int deleteByCommentAndReplies(@Param("commentId") UUID commentId, @Param("replyType") String replyType);

    @Modifying
    @Query(value = "DELETE FROM notifications WHERE collab_id = :collabId", nativeQuery = true)
    int deleteByCollab(@Param("collabId") UUID collabId);

    @Modifying
    @Query(value = "DELETE FROM notifications WHERE recipient_id = :userId OR actor_id = :userId", nativeQuery = true)
    int deleteByUser(@Param("userId") UUID userId);

    @Modifying
    @Query(value = """
            DELETE FROM notifications
             WHERE (recipient_id = :userId AND actor_id = :otherUserId)
                OR (recipient_id = :otherUserId AND actor_id = :userId)
            """, nativeQuery = true)
    int deleteBetweenUsers(@Param("userId") UUID userId, @Param("otherUserId") UUID otherUserId);
}
