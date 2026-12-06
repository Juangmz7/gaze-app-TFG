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

/** Read model of a post from x.post.events; deletions are soft so late events are recognised. */
@Getter
@Setter
@Entity
@NoArgsConstructor
@AllArgsConstructor
@Table(name = "posts")
public class PostReadModelEntity {

    @Id
    @Column(name = "post_id", nullable = false, updatable = false)
    private UUID postId;

    @Column(name = "owner_id", nullable = false)
    private UUID ownerId;

    @Column(name = "caption", columnDefinition = "TEXT")
    private String caption;

    @Column(name = "cover_thumbnail_url", length = 2048)
    private String coverThumbnailUrl;

    @Column(name = "deleted", nullable = false)
    private boolean deleted;

    @Column(name = "last_event_at", nullable = false)
    private Instant lastEventAt;
}
