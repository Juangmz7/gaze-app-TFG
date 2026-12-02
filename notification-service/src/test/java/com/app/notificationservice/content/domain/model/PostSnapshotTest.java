package com.app.notificationservice.content.domain.model;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.app.notificationservice.content.domain.exception.InvalidContentReadModelException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PostSnapshotTest {

    private static final UUID POST_ID = UUID.randomUUID();
    private static final UUID OWNER_ID = UUID.randomUUID();
    private static final Instant VERSION = Instant.parse("2026-12-01T10:00:00.123456789Z");

    @Test
    void shouldPickTheThumbnailOfTheLowestOrderMedia() {
        var snapshot = PostSnapshot.of(POST_ID, OWNER_ID, "caption", List.of(
                new PostMedia("https://blob/second.mp4", "https://blob/second-thumb.jpg", "VIDEO", 1),
                new PostMedia("https://blob/first.mp4", "https://blob/first-thumb.jpg", "VIDEO", 0),
                new PostMedia("https://blob/third.jpg", "https://blob/third-thumb.jpg", "IMAGE", 2)
        ), VERSION);

        assertThat(snapshot.coverThumbnailUrl()).isEqualTo("https://blob/first-thumb.jpg");
        assertThat(snapshot.caption()).isEqualTo("caption");
        assertThat(snapshot.version()).isEqualTo(Instant.parse("2026-12-01T10:00:00.123456Z"));
    }

    @Test
    void shouldUseTheImageItselfWhenTheFirstMediaIsAnImageWithoutThumbnail() {
        var snapshot = PostSnapshot.of(POST_ID, OWNER_ID, null, List.of(
                new PostMedia("https://blob/first.jpg", null, "IMAGE", 0),
                new PostMedia("https://blob/second.mp4", "https://blob/second-thumb.jpg", "VIDEO", 1)
        ), VERSION);

        assertThat(snapshot.coverThumbnailUrl()).isEqualTo("https://blob/first.jpg");
    }

    @Test
    void shouldHaveNoCoverWhenTheFirstMediaIsAVideoWithoutThumbnail() {
        var snapshot = PostSnapshot.of(POST_ID, OWNER_ID, null, List.of(
                new PostMedia("https://blob/first.mp4", " ", "VIDEO", 0)
        ), VERSION);

        assertThat(snapshot.coverThumbnailUrl()).isNull();
    }

    @Test
    void shouldHaveNoCoverWithoutMedia() {
        var withNullItem = new ArrayList<PostMedia>(Arrays.asList((PostMedia) null));

        assertThat(PostSnapshot.of(POST_ID, OWNER_ID, null, null, VERSION).coverThumbnailUrl()).isNull();
        assertThat(PostSnapshot.of(POST_ID, OWNER_ID, null, List.of(), VERSION).coverThumbnailUrl()).isNull();
        assertThat(PostSnapshot.of(POST_ID, OWNER_ID, null, withNullItem, VERSION).coverThumbnailUrl()).isNull();
    }

    @Test
    void shouldRejectAPostWithoutIdOwnerOrVersion() {
        assertThatThrownBy(() -> PostSnapshot.of(null, OWNER_ID, null, List.of(), VERSION))
                .isInstanceOf(InvalidContentReadModelException.class);
        assertThatThrownBy(() -> PostSnapshot.of(POST_ID, null, null, List.of(), VERSION))
                .isInstanceOf(InvalidContentReadModelException.class);
        assertThatThrownBy(() -> PostSnapshot.of(POST_ID, OWNER_ID, null, List.of(), null))
                .isInstanceOf(InvalidContentReadModelException.class);
    }
}
