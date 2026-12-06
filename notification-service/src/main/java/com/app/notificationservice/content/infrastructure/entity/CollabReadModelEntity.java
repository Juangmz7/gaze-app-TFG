package com.app.notificationservice.content.infrastructure.entity;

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
 * Read model of a collab from x.post.events. The owner and title are null only for a tombstone of a
 * collab deleted before it was projected (CollabDeletedEvent carries neither).
 */
@Getter
@Setter
@Entity
@NoArgsConstructor
@AllArgsConstructor
@Table(name = "collabs")
public class CollabReadModelEntity {

    @Id
    @Column(name = "collab_id", nullable = false, updatable = false)
    private UUID collabId;

    @Column(name = "owner_id")
    private UUID ownerId;

    @Column(name = "title")
    private String title;

    @Column(name = "status", length = 32)
    private String status;

    @Column(name = "deleted", nullable = false)
    private boolean deleted;

    @Column(name = "last_event_at", nullable = false)
    private Instant lastEventAt;
}
