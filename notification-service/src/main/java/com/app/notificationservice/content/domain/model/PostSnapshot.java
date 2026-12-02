package com.app.notificationservice.content.domain.model;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import com.app.notificationservice.content.domain.exception.InvalidContentReadModelException;

/** State of a post as of {@code version}: what a notification row shows about it. */
public record PostSnapshot(UUID postId, UUID ownerId, String caption, String coverThumbnailUrl, Instant version) {

    public PostSnapshot {
        if (postId == null) {
            throw new InvalidContentReadModelException("postId must not be null");
        }
        if (ownerId == null) {
            throw new InvalidContentReadModelException("ownerId must not be null");
        }
        if (version == null) {
            throw new InvalidContentReadModelException("version must not be null");
        }
        version = version.truncatedTo(ChronoUnit.MICROS);
    }

    public static PostSnapshot of(UUID postId, UUID ownerId, String caption, List<PostMedia> media, Instant version) {
        return new PostSnapshot(postId, ownerId, caption, coverThumbnailUrl(media), version);
    }

    /**
     * The cover is the thumbnail of the media with the lowest order; an image without a thumbnail is
     * its own cover. A video without a thumbnail has no cover.
     */
    static String coverThumbnailUrl(List<PostMedia> media) {
        if (media == null) {
            return null;
        }
        return media.stream()
                .filter(Objects::nonNull)
                .min(Comparator.comparingInt(PostMedia::order))
                .map(PostSnapshot::coverOf)
                .orElse(null);
    }

    private static String coverOf(PostMedia media) {
        if (media.thumbnailUrl() != null && !media.thumbnailUrl().isBlank()) {
            return media.thumbnailUrl();
        }
        return media.isImage() ? media.url() : null;
    }
}
