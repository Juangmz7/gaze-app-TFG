package com.app.notificationservice.user.infrastructure.repository;

import java.time.Instant;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.app.notificationservice.user.infrastructure.entity.BlockReadModelEntity;
import com.app.notificationservice.user.infrastructure.entity.BlockReadModelId;

public interface BlockReadModelJpaRepository extends JpaRepository<BlockReadModelEntity, BlockReadModelId> {

    @Modifying
    @Query(value = """
            INSERT INTO blocks (blocker_id, blocked_id, created_at)
            VALUES (:blockerId, :blockedId, :createdAt)
            ON CONFLICT (blocker_id, blocked_id) DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(@Param("blockerId") UUID blockerId,
                       @Param("blockedId") UUID blockedId,
                       @Param("createdAt") Instant createdAt);

    @Modifying
    @Query(value = "DELETE FROM blocks WHERE blocker_id = :blockerId AND blocked_id = :blockedId",
            nativeQuery = true)
    int deleteBlock(@Param("blockerId") UUID blockerId, @Param("blockedId") UUID blockedId);

    @Query(value = """
            SELECT EXISTS (
                SELECT 1 FROM blocks
                 WHERE (blocker_id = :userId AND blocked_id = :otherUserId)
                    OR (blocker_id = :otherUserId AND blocked_id = :userId)
            )
            """, nativeQuery = true)
    boolean existsBetween(@Param("userId") UUID userId, @Param("otherUserId") UUID otherUserId);
}
