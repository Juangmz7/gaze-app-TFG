package com.app.notificationservice.notification.infrastructure.mapper;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import com.app.notificationservice.notification.domain.enums.NotificationType;
import com.app.notificationservice.notification.testutil.NotificationViewMother;
import com.app.notificationservice.shared.application.media.MediaReadUrlSigner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class NotificationResponseMapperTest {

    private final List<String> signedUrls = new ArrayList<>();
    private final MediaReadUrlSigner signer = url -> {
        signedUrls.add(url);
        return url == null ? null : url + "?sig=test";
    };
    private final NotificationResponseMapper mapper = new NotificationResponseMapper(signer);

    @Test
    void shouldMapTheItemFieldsTheAppReads() {
        var view = NotificationViewMother.unread(NotificationType.POST_COMMENT);

        var response = mapper.toResponse(view);

        assertThat(response.id()).isEqualTo(view.id());
        assertThat(response.type()).isEqualTo(NotificationType.POST_COMMENT);
        assertThat(response.category()).isEqualTo("comments");
        assertThat(response.createdAt()).isEqualTo(view.lastActivityAt());
        assertThat(response.read()).isFalse();
        assertThat(response.readAt()).isNull();
        assertThat(response.actor().userId()).isEqualTo(view.actorId());
        assertThat(response.actor().username()).isEqualTo("alice");
        assertThat(response.actorCount()).isEqualTo(3);
        assertThat(response.post().postId()).isEqualTo(view.postId());
        assertThat(response.post().caption()).isEqualTo("caption");
        assertThat(response.commentId()).isEqualTo(view.commentId());
        assertThat(response.preview()).isEqualTo("preview");
    }

    @Test
    void shouldCarryTheReadFlagAndTime() {
        var readAt = Instant.parse("2026-12-02T08:00:00Z");

        var response = mapper.toResponse(NotificationViewMother.read(NotificationType.FOLLOW, readAt));

        assertThat(response.read()).isTrue();
        assertThat(response.readAt()).isEqualTo(readAt);
    }

    @Test
    void shouldReadSignThePictureAndTheCoverOnTheWayOut() {
        var response = mapper.toResponse(NotificationViewMother.unread(NotificationType.POST_LIKE));

        assertThat(response.actor().pictureUrl()).isEqualTo(NotificationViewMother.PICTURE_URL + "?sig=test");
        assertThat(response.post().coverThumbnailUrl()).isEqualTo(NotificationViewMother.COVER_URL + "?sig=test");
        assertThat(signedUrls).containsExactly(NotificationViewMother.PICTURE_URL, NotificationViewMother.COVER_URL);
    }

    @Test
    void shouldShowOnlyTheActorForAFollow() {
        var response = mapper.toResponse(NotificationViewMother.unread(NotificationType.FOLLOW));

        assertThat(response.category()).isEqualTo("other");
        assertThat(response.actor()).isNotNull();
        assertThat(response.post()).isNull();
        assertThat(response.commentId()).isNull();
        assertThat(response.preview()).isNull();
        assertThat(response.collabId()).isNull();
        assertThat(response.collabTitle()).isNull();
        assertThat(signedUrls).containsExactly(NotificationViewMother.PICTURE_URL);
    }

    @ParameterizedTest
    @EnumSource(value = NotificationType.class, names = {"POST_LIKE", "POST_SHARE"})
    void shouldShowThePostWithoutCommentOrCollabForPostLikesAndShares(NotificationType type) {
        var response = mapper.toResponse(NotificationViewMother.unread(type));

        assertThat(response.post()).isNotNull();
        assertThat(response.commentId()).isNull();
        assertThat(response.preview()).isNull();
        assertThat(response.collabId()).isNull();
        assertThat(response.collabTitle()).isNull();
    }

    @ParameterizedTest
    @EnumSource(value = NotificationType.class, names = {"POST_COMMENT", "COMMENT_REPLY", "COMMENT_LIKE"})
    void shouldShowThePostAndTheCommentForCommentTypes(NotificationType type) {
        var view = NotificationViewMother.unread(type);

        var response = mapper.toResponse(view);

        assertThat(response.post()).isNotNull();
        assertThat(response.commentId()).isEqualTo(view.commentId());
        assertThat(response.preview()).isEqualTo(view.commentPreview());
        assertThat(response.collabId()).isNull();
        assertThat(response.collabTitle()).isNull();
    }

    @ParameterizedTest
    @EnumSource(value = NotificationType.class, names = {"COLLAB_REQUEST", "COLLAB_REQUEST_ACCEPTED",
            "COLLAB_REQUEST_DECLINED"})
    void shouldShowTheCollabOnlyForCollabTypes(NotificationType type) {
        var view = NotificationViewMother.unread(type);

        var response = mapper.toResponse(view);

        assertThat(response.category()).isEqualTo("collaborations");
        assertThat(response.collabId()).isEqualTo(view.collabId());
        assertThat(response.collabTitle()).isEqualTo("collab title");
        assertThat(response.post()).isNull();
        assertThat(response.commentId()).isNull();
        assertThat(response.preview()).isNull();
    }

    @Test
    void shouldFallBackToNullsWhenTheActorAndThePostAreNotProjected() {
        var view = NotificationViewMother.withoutDisplayData(NotificationType.POST_LIKE);

        var response = mapper.toResponse(view);

        assertThat(response.actor().userId()).isEqualTo(view.actorId());
        assertThat(response.actor().username()).isNull();
        assertThat(response.actor().pictureUrl()).isNull();
        assertThat(response.post().postId()).isEqualTo(view.postId());
        assertThat(response.post().caption()).isNull();
        assertThat(response.post().coverThumbnailUrl()).isNull();
    }

    @Test
    void shouldRejectANullView() {
        assertThatThrownBy(() -> mapper.toResponse(null)).isInstanceOf(NullPointerException.class);
    }
}
