package com.app.notificationservice.content.infrastructure.repository;

import java.time.Instant;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.app.notificationservice.content.infrastructure.entity.CollabReadModelEntity;

public interface CollabReadModelJpaRepository extends JpaRepository<CollabReadModelEntity, UUID> {

    @Modifying
    @Query(value = """
            INSERT INTO collabs (collab_id, owner_id, title, status, deleted, last_event_at)
            VALUES (:collabId, :ownerId, CAST(:title AS VARCHAR(255)), CAST(:status AS VARCHAR(32)), false, :version)
            ON CONFLICT (collab_id) DO UPDATE
               SET owner_id = EXCLUDED.owner_id,
                   title = EXCLUDED.title,
                   status = EXCLUDED.status,
                   last_event_at = EXCLUDED.last_event_at
             WHERE collabs.last_event_at <= EXCLUDED.last_event_at
               AND collabs.deleted = false
            """, nativeQuery = true)
    int upsert(@Param("collabId") UUID collabId,
               @Param("ownerId") UUID ownerId,
               @Param("title") String title,
               @Param("status") String status,
               @Param("version") Instant version);

    @Modifying
    @Query(value = """
            INSERT INTO collabs (collab_id, owner_id, title, status, deleted, last_event_at)
            VALUES (:collabId, NULL, NULL, NULL, true, :occurredAt)
            ON CONFLICT (collab_id) DO UPDATE
               SET deleted = true,
                   last_event_at = GREATEST(collabs.last_event_at, EXCLUDED.last_event_at)
            """, nativeQuery = true)
    int markDeleted(@Param("collabId") UUID collabId, @Param("occurredAt") Instant occurredAt);
}
