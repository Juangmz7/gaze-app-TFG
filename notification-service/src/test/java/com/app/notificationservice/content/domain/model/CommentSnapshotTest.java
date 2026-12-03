package com.app.notificationservice.content.domain.model;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.app.notificationservice.content.domain.exception.InvalidContentReadModelException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CommentSnapshotTest {

    private static final UUID COMMENT_ID = UUID.randomUUID();
    private static final UUID POST_ID = UUID.randomUUID();
    private static final UUID AUTHOR_ID = UUID.randomUUID();
    private static final Instant VERSION = Instant.parse("2026-12-01T10:00:00Z");

    @Test
    void shouldKeepAShortCommentWhole() {
        var snapshot = CommentSnapshot.of(COMMENT_ID, POST_ID, AUTHOR_ID, null, "Nice shot!", VERSION);

        assertThat(snapshot.preview()).isEqualTo("Nice shot!");
    }

    @Test
    void shouldCutThePreviewToTheFirstHundredCharacters() {
        var content = "a".repeat(100) + "tail";

        var snapshot = CommentSnapshot.of(COMMENT_ID, POST_ID, AUTHOR_ID, null, content, VERSION);

        assertThat(snapshot.preview()).isEqualTo("a".repeat(100));
    }

    @Test
    void shouldCountCharactersNotUtf16UnitsAndNeverSplitASurrogatePair() {
        var content = "😀".repeat(101);

        var preview = CommentSnapshot.of(COMMENT_ID, POST_ID, AUTHOR_ID, null, content, VERSION).preview();

        assertThat(preview.codePointCount(0, preview.length())).isEqualTo(CommentSnapshot.PREVIEW_MAX_LENGTH);
        assertThat(preview).isEqualTo("😀".repeat(100));
    }

    @Test
    void shouldKeepTheRepliedCommentAndANullPreviewForNullContent() {
        var replyTo = UUID.randomUUID();

        var snapshot = CommentSnapshot.of(COMMENT_ID, POST_ID, AUTHOR_ID, replyTo, null, VERSION);

        assertThat(snapshot.replyTo()).isEqualTo(replyTo);
        assertThat(snapshot.preview()).isNull();
    }

    @Test
    void shouldRejectACommentWithoutItsIds() {
        assertThatThrownBy(() -> CommentSnapshot.of(null, POST_ID, AUTHOR_ID, null, "x", VERSION))
                .isInstanceOf(InvalidContentReadModelException.class);
        assertThatThrownBy(() -> CommentSnapshot.of(COMMENT_ID, null, AUTHOR_ID, null, "x", VERSION))
                .isInstanceOf(InvalidContentReadModelException.class);
        assertThatThrownBy(() -> CommentSnapshot.of(COMMENT_ID, POST_ID, null, null, "x", VERSION))
                .isInstanceOf(InvalidContentReadModelException.class);
        assertThatThrownBy(() -> CommentSnapshot.of(COMMENT_ID, POST_ID, AUTHOR_ID, null, "x", null))
                .isInstanceOf(InvalidContentReadModelException.class);
    }
}
