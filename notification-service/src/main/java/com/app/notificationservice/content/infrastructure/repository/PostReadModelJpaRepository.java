package com.app.notificationservice.content.infrastructure.repository;

import java.time.Instant;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.app.notificationservice.content.infrastructure.entity.PostReadModelEntity;

public interface PostReadModelJpaRepository extends JpaRepository<PostReadModelEntity, UUID> {

    @Modifying
    @Query(value = """
            INSERT INTO posts (post_id, owner_id, caption, cover_thumbnail_url, deleted, last_event_at)
            VALUES (:postId, :ownerId, CAST(:caption AS TEXT), CAST(:coverThumbnailUrl AS VARCHAR(2048)), false,
                    :version)
            ON CONFLICT (post_id) DO UPDATE
               SET owner_id = EXCLUDED.owner_id,
                   caption = EXCLUDED.caption,
                   cover_thumbnail_url = EXCLUDED.cover_thumbnail_url,
                   last_event_at = EXCLUDED.last_event_at
             WHERE posts.last_event_at <= EXCLUDED.last_event_at
               AND posts.deleted = false
            """, nativeQuery = true)
    int upsert(@Param("postId") UUID postId,
               @Param("ownerId") UUID ownerId,
               @Param("caption") String caption,
               @Param("coverThumbnailUrl") String coverThumbnailUrl,
               @Param("version") Instant version);

    @Modifying
    @Query(value = """
            INSERT INTO posts (post_id, owner_id, caption, cover_thumbnail_url, deleted, last_event_at)
            VALUES (:postId, :ownerId, NULL, NULL, true, :occurredAt)
            ON CONFLICT (post_id) DO UPDATE
               SET deleted = true,
                   last_event_at = GREATEST(posts.last_event_at, EXCLUDED.last_event_at)
            """, nativeQuery = true)
    int markDeleted(@Param("postId") UUID postId,
                    @Param("ownerId") UUID ownerId,
                    @Param("occurredAt") Instant occurredAt);
}
