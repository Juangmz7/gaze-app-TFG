package com.app.notificationservice.content.domain.model;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import com.app.notificationservice.content.domain.exception.InvalidContentReadModelException;

/** State of a comment as of {@code version}; {@code replyTo} is the comment it answers, if any. */
public record CommentSnapshot(
        UUID commentId,
        UUID postId,
        UUID authorId,
        UUID replyTo,
        String preview,
        Instant version
) {

    public static final int PREVIEW_MAX_LENGTH = 100;

    public CommentSnapshot {
        if (commentId == null) {
            throw new InvalidContentReadModelException("commentId must not be null");
        }
        if (postId == null) {
            throw new InvalidContentReadModelException("postId must not be null");
        }
        if (authorId == null) {
            throw new InvalidContentReadModelException("authorId must not be null");
        }
        if (version == null) {
            throw new InvalidContentReadModelException("version must not be null");
        }
        version = version.truncatedTo(ChronoUnit.MICROS);
    }

    public static CommentSnapshot of(
            UUID commentId, UUID postId, UUID authorId, UUID replyTo, String content, Instant version) {
        return new CommentSnapshot(commentId, postId, authorId, replyTo, preview(content), version);
    }

    /** The first {@value #PREVIEW_MAX_LENGTH} characters (code points, never half a surrogate pair). */
    static String preview(String content) {
        if (content == null) {
            return null;
        }
        if (content.codePointCount(0, content.length()) <= PREVIEW_MAX_LENGTH) {
            return content;
        }
        return content.substring(0, content.offsetByCodePoints(0, PREVIEW_MAX_LENGTH));
    }
}
