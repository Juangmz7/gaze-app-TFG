package com.app.notificationservice.user.infrastructure.entity;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Read model of a user from x.user.events. Written only through the guarded native upserts of
 * {@code UserReadModelJpaRepository}; a deleted user stays as a DELETED row (tombstone).
 */
@Getter
@Setter
@Entity
@NoArgsConstructor
@AllArgsConstructor
@Table(name = "users")
public class UserReadModelEntity {

    @Id
    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "username")
    private String username;

    @Column(name = "picture_url", length = 2048)
    private String pictureUrl;

    @Column(name = "account_status", nullable = false, length = 32)
    private String accountStatus;

    @Column(name = "last_event_at", nullable = false)
    private Instant lastEventAt;
}
