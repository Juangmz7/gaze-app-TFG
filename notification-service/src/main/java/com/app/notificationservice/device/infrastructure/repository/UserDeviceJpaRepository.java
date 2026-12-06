package com.app.notificationservice.device.infrastructure.repository;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.app.notificationservice.device.infrastructure.entity.UserDeviceEntity;

public interface UserDeviceJpaRepository extends JpaRepository<UserDeviceEntity, UUID> {

    /** One statement: a known token moves to the caller and becomes active again; returns the device id. */
    @Transactional
    @Query(value = """
            INSERT INTO user_devices (id, user_id, token, platform, active, created_at, last_seen_at, deactivated_at)
            VALUES (:id, :userId, :token, :platform, true, now(), now(), NULL)
            ON CONFLICT (token) DO UPDATE
               SET user_id = EXCLUDED.user_id,
                   platform = EXCLUDED.platform,
                   active = true,
                   last_seen_at = now(),
                   deactivated_at = NULL
            RETURNING id
            """, nativeQuery = true)
    UUID register(@Param("id") UUID id,
                  @Param("userId") UUID userId,
                  @Param("token") String token,
                  @Param("platform") String platform);

    @Modifying
    @Transactional
    @Query(value = "DELETE FROM user_devices WHERE token = :token AND user_id = :userId", nativeQuery = true)
    int deleteByTokenAndUserId(@Param("token") String token, @Param("userId") UUID userId);

    /** Called by the push dispatcher with no transaction open: its own short transaction. */
    @Modifying
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @Query(value = """
            UPDATE user_devices SET active = false, deactivated_at = now()
             WHERE id = :id AND active = true
            """, nativeQuery = true)
    int deactivateIfActive(@Param("id") UUID id);
}
