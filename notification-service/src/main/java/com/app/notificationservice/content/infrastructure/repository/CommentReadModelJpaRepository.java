package com.app.notificationservice.content.infrastructure.repository;

import java.time.Instant;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.app.notificationservice.content.infrastructure.entity.CommentReadModelEntity;

public interface CommentReadModelJpaRepository extends JpaRepository<CommentReadModelEntity, UUID> {

    @Modifying
    @Query(value = """
            INSERT INTO comments (comment_id, post_id, author_id, reply_to, preview, deleted, last_event_at)
            VALUES (:commentId, :postId, :authorId, CAST(:replyTo AS UUID), CAST(:preview AS VARCHAR(100)), false,
                    :version)
            ON CONFLICT (comment_id) DO UPDATE
               SET post_id = EXCLUDED.post_id,
                   author_id = EXCLUDED.author_id,
                   reply_to = EXCLUDED.reply_to,
                   preview = EXCLUDED.preview,
                   last_event_at = EXCLUDED.last_event_at
             WHERE comments.last_event_at <= EXCLUDED.last_event_at
               AND comments.deleted = false
            """, nativeQuery = true)
    int upsert(@Param("commentId") UUID commentId,
               @Param("postId") UUID postId,
               @Param("authorId") UUID authorId,
               @Param("replyTo") UUID replyTo,
               @Param("preview") String preview,
               @Param("version") Instant version);

    @Modifying
    @Query(value = """
            INSERT INTO comments (comment_id, post_id, author_id, reply_to, preview, deleted, last_event_at)
            VALUES (:commentId, :postId, :authorId, NULL, NULL, true, :occurredAt)
            ON CONFLICT (comment_id) DO UPDATE
               SET deleted = true,
                   last_event_at = GREATEST(comments.last_event_at, EXCLUDED.last_event_at)
            """, nativeQuery = true)
    int markDeleted(@Param("commentId") UUID commentId,
                    @Param("postId") UUID postId,
                    @Param("authorId") UUID authorId,
                    @Param("occurredAt") Instant occurredAt);
}
