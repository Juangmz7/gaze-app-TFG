package com.app.notificationservice.content.infrastructure.entity;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Read model of a comment from x.post.events; deletions are soft so late events are recognised. */
@Getter
@Setter
@Entity
@NoArgsConstructor
@AllArgsConstructor
@Table(
        name = "comments",
        indexes = {
                @Index(name = "idx_comments_reply_to", columnList = "reply_to")
        }
)
public class CommentReadModelEntity {

    @Id
    @Column(name = "comment_id", nullable = false, updatable = false)
    private UUID commentId;

    @Column(name = "post_id", nullable = false)
    private UUID postId;

    @Column(name = "author_id", nullable = false)
    private UUID authorId;

    @Column(name = "reply_to")
    private UUID replyTo;

    @Column(name = "preview", length = 100)
    private String preview;

    @Column(name = "deleted", nullable = false)
    private boolean deleted;

    @Column(name = "last_event_at", nullable = false)
    private Instant lastEventAt;
}
