package com.app.notificationservice.user.infrastructure.repository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.app.notificationservice.user.infrastructure.entity.UserReadModelEntity;

public interface UserReadModelJpaRepository extends JpaRepository<UserReadModelEntity, UUID> {

    @Modifying
    @Query(value = """
            INSERT INTO users (user_id, username, picture_url, account_status, last_event_at)
            VALUES (:userId, CAST(:username AS VARCHAR(255)), NULL, :accountStatus, :version)
            ON CONFLICT (user_id) DO UPDATE
               SET username = EXCLUDED.username,
                   last_event_at = EXCLUDED.last_event_at
             WHERE users.last_event_at <= EXCLUDED.last_event_at
               AND users.account_status <> :deletedStatus
            """, nativeQuery = true)
    int register(@Param("userId") UUID userId,
                 @Param("username") String username,
                 @Param("accountStatus") String accountStatus,
                 @Param("version") Instant version,
                 @Param("deletedStatus") String deletedStatus);

    @Modifying
    @Query(value = """
            INSERT INTO users (user_id, username, picture_url, account_status, last_event_at)
            VALUES (:userId, CAST(:username AS VARCHAR(255)), CAST(:pictureUrl AS VARCHAR(2048)),
                    COALESCE(CAST(:accountStatus AS VARCHAR(32)), :defaultStatus), :version)
            ON CONFLICT (user_id) DO UPDATE
               SET username = EXCLUDED.username,
                   picture_url = EXCLUDED.picture_url,
                   account_status = COALESCE(CAST(:accountStatus AS VARCHAR(32)), users.account_status),
                   last_event_at = EXCLUDED.last_event_at
             WHERE users.last_event_at <= EXCLUDED.last_event_at
               AND users.account_status <> :deletedStatus
            """, nativeQuery = true)
    int update(@Param("userId") UUID userId,
               @Param("username") String username,
               @Param("pictureUrl") String pictureUrl,
               @Param("accountStatus") String accountStatus,
               @Param("defaultStatus") String defaultStatus,
               @Param("version") Instant version,
               @Param("deletedStatus") String deletedStatus);

    @Modifying
    @Query(value = """
            INSERT INTO users (user_id, username, picture_url, account_status, last_event_at)
            VALUES (:userId, NULL, NULL, :deletedStatus, :occurredAt)
            ON CONFLICT (user_id) DO UPDATE
               SET account_status = EXCLUDED.account_status,
                   last_event_at = GREATEST(users.last_event_at, EXCLUDED.last_event_at)
            """, nativeQuery = true)
    int markDeleted(@Param("userId") UUID userId,
                    @Param("occurredAt") Instant occurredAt,
                    @Param("deletedStatus") String deletedStatus);

    @Query("SELECT user.accountStatus FROM UserReadModelEntity user WHERE user.userId = :userId")
    Optional<String> findAccountStatus(@Param("userId") UUID userId);
}
