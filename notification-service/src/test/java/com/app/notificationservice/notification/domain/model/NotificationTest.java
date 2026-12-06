package com.app.notificationservice.notification.domain.model;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import com.app.notificationservice.notification.domain.enums.NotificationType;
import com.app.notificationservice.notification.domain.exception.InvalidNotificationException;
import com.app.notificationservice.notification.domain.model.valueobj.ActorId;
import com.app.notificationservice.notification.domain.model.valueobj.GroupKey;
import com.app.notificationservice.notification.domain.model.valueobj.NotificationTarget;
import com.app.notificationservice.notification.domain.model.valueobj.RecipientId;
import com.app.notificationservice.notification.domain.model.valueobj.SourceEventId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class NotificationTest {

    private static final SourceEventId EVENT = new SourceEventId(UUID.randomUUID());
    private static final RecipientId RECIPIENT = new RecipientId(UUID.randomUUID());
    private static final ActorId ACTOR = new ActorId(UUID.randomUUID());
    private static final UUID POST_ID = UUID.randomUUID();
    private static final UUID COMMENT_ID = UUID.randomUUID();
    private static final UUID REPLIED_COMMENT_ID = UUID.randomUUID();
    private static final UUID COLLAB_ID = UUID.randomUUID();
    private static final Instant OCCURRED_AT = Instant.parse("2026-12-01T10:15:30.123456789Z");

    @Test
    void shouldBuildAPostLikeAboutThePostWithAGeneratedIdAndMicrosecondTimestamp() {
        var notification = Notification.postLike(EVENT, RECIPIENT, ACTOR, POST_ID, OCCURRED_AT);

        assertThat(notification.id()).isNotNull();
        assertThat(notification.type()).isEqualTo(NotificationType.POST_LIKE);
        assertThat(notification.target()).isEqualTo(NotificationTarget.post(POST_ID));
        assertThat(notification.recipientId()).isEqualTo(RECIPIENT);
        assertThat(notification.actorId()).isEqualTo(ACTOR);
        assertThat(notification.sourceEventId()).isEqualTo(EVENT);
        assertThat(notification.createdAt()).isEqualTo(Instant.parse("2026-12-01T10:15:30.123456Z"));
    }

    @Test
    void shouldGenerateADifferentIdForEveryNotification() {
        var first = Notification.follow(EVENT, RECIPIENT, ACTOR, OCCURRED_AT);
        var second = Notification.follow(EVENT, RECIPIENT, ACTOR, OCCURRED_AT);

        assertThat(first.id()).isNotEqualTo(second.id());
    }

    @Test
    void shouldRejectMissingTargetsForTheirType() {
        assertThatThrownBy(() -> Notification.postLike(EVENT, RECIPIENT, ACTOR, null, OCCURRED_AT))
                .isInstanceOf(InvalidNotificationException.class).hasMessageContaining("postId");
        assertThatThrownBy(() -> Notification.postShare(EVENT, RECIPIENT, ACTOR, null, OCCURRED_AT))
                .isInstanceOf(InvalidNotificationException.class).hasMessageContaining("postId");
        assertThatThrownBy(() -> Notification.postComment(EVENT, RECIPIENT, ACTOR, POST_ID, null, OCCURRED_AT))
                .isInstanceOf(InvalidNotificationException.class).hasMessageContaining("commentId");
        assertThatThrownBy(() -> Notification.commentReply(EVENT, RECIPIENT, ACTOR, null, COMMENT_ID,
                REPLIED_COMMENT_ID, OCCURRED_AT))
                .isInstanceOf(InvalidNotificationException.class).hasMessageContaining("postId");
        assertThatThrownBy(() -> Notification.commentReply(EVENT, RECIPIENT, ACTOR, POST_ID, COMMENT_ID, null,
                OCCURRED_AT))
                .isInstanceOf(InvalidNotificationException.class).hasMessageContaining("repliedCommentId");
        assertThatThrownBy(() -> Notification.commentLike(EVENT, RECIPIENT, ACTOR, POST_ID, null, OCCURRED_AT))
                .isInstanceOf(InvalidNotificationException.class).hasMessageContaining("commentId");
        assertThatThrownBy(() -> Notification.collabRequest(EVENT, RECIPIENT, ACTOR, null, OCCURRED_AT))
                .isInstanceOf(InvalidNotificationException.class).hasMessageContaining("collabId");
        assertThatThrownBy(() -> Notification.collabRequestAccepted(EVENT, RECIPIENT, ACTOR, null, OCCURRED_AT))
                .isInstanceOf(InvalidNotificationException.class).hasMessageContaining("collabId");
        assertThatThrownBy(() -> Notification.collabRequestDeclined(EVENT, RECIPIENT, ACTOR, null, OCCURRED_AT))
                .isInstanceOf(InvalidNotificationException.class).hasMessageContaining("collabId");
    }

    @Test
    void shouldRejectMissingParticipantsAndTimestamp() {
        assertThatThrownBy(() -> Notification.follow(null, RECIPIENT, ACTOR, OCCURRED_AT))
                .isInstanceOf(InvalidNotificationException.class);
        assertThatThrownBy(() -> Notification.follow(EVENT, null, ACTOR, OCCURRED_AT))
                .isInstanceOf(InvalidNotificationException.class);
        assertThatThrownBy(() -> Notification.follow(EVENT, RECIPIENT, null, OCCURRED_AT))
                .isInstanceOf(InvalidNotificationException.class);
        assertThatThrownBy(() -> Notification.follow(EVENT, RECIPIENT, ACTOR, null))
                .isInstanceOf(InvalidNotificationException.class);
        assertThatThrownBy(() -> new RecipientId(null)).isInstanceOf(InvalidNotificationException.class);
    }

    @ParameterizedTest
    @EnumSource(NotificationType.class)
    void shouldCreateEveryTypeFromItsExpectedTarget(NotificationType type) {
        var target = expectedTarget(type);

        var notification = Notification.create(type, EVENT, RECIPIENT, ACTOR, target, OCCURRED_AT);

        assertThat(notification.type()).isEqualTo(type);
        assertThat(notification.target()).isEqualTo(target);
    }

    @Test
    void shouldRejectATargetTheTypeDoesNotUse() {
        var followAboutAPost = NotificationTarget.post(POST_ID);

        assertThatThrownBy(() -> Notification.create(
                NotificationType.FOLLOW, EVENT, RECIPIENT, ACTOR, followAboutAPost, OCCURRED_AT))
                .isInstanceOf(InvalidNotificationException.class)
                .hasMessageContaining("FOLLOW");
        assertThatThrownBy(() -> Notification.create(
                NotificationType.POST_LIKE, EVENT, RECIPIENT, ACTOR, NotificationTarget.comment(POST_ID, COMMENT_ID),
                OCCURRED_AT))
                .isInstanceOf(InvalidNotificationException.class);
        assertThatThrownBy(() -> Notification.create(
                NotificationType.POST_COMMENT, EVENT, RECIPIENT, ACTOR,
                NotificationTarget.reply(POST_ID, COMMENT_ID, REPLIED_COMMENT_ID), OCCURRED_AT))
                .isInstanceOf(InvalidNotificationException.class);
    }

    @Test
    void shouldRejectAReplyWithoutTheCommentItReplies() {
        var replyWithoutRepliedComment = NotificationTarget.comment(POST_ID, COMMENT_ID);

        assertThatThrownBy(() -> Notification.create(
                NotificationType.COMMENT_REPLY, EVENT, RECIPIENT, ACTOR, replyWithoutRepliedComment, OCCURRED_AT))
                .isInstanceOf(InvalidNotificationException.class)
                .hasMessageContaining("repliedCommentId");
    }

    @Test
    void shouldExposeTheGroupKeyOfItsTypeAndTarget() {
        var like = Notification.postLike(EVENT, RECIPIENT, ACTOR, POST_ID, OCCURRED_AT);
        var reply = Notification.commentReply(EVENT, RECIPIENT, ACTOR, POST_ID, COMMENT_ID, REPLIED_COMMENT_ID,
                OCCURRED_AT);
        var request = Notification.collabRequest(EVENT, RECIPIENT, ACTOR, COLLAB_ID, OCCURRED_AT);

        assertThat(like.groupKey()).isEqualTo(new GroupKey("post:%s".formatted(POST_ID)));
        assertThat(reply.groupKey()).isEqualTo(new GroupKey("comment:%s".formatted(REPLIED_COMMENT_ID)));
        assertThat(request.groupKey()).isEqualTo(new GroupKey("notification:%s".formatted(request.id().value())));
    }

    @Test
    void shouldRejectAMissingTypeOrTarget() {
        assertThatThrownBy(() -> Notification.create(null, EVENT, RECIPIENT, ACTOR, NotificationTarget.none(),
                OCCURRED_AT)).isInstanceOf(InvalidNotificationException.class);
        assertThatThrownBy(() -> Notification.create(NotificationType.FOLLOW, EVENT, RECIPIENT, ACTOR, null,
                OCCURRED_AT)).isInstanceOf(InvalidNotificationException.class);
    }

    @Test
    void shouldGiveTheSameDedupKeyToTheSameActionOfTheSameActorOnTheSameTarget() {
        var original = Notification.postLike(EVENT, RECIPIENT, ACTOR, POST_ID, OCCURRED_AT);
        var redone = Notification.postLike(new SourceEventId(UUID.randomUUID()), RECIPIENT, ACTOR, POST_ID,
                OCCURRED_AT.plusSeconds(60));

        assertThat(redone.dedupKey()).isEqualTo(original.dedupKey());
    }

    @Test
    void shouldGiveDifferentDedupKeysToDifferentTypesActorsOrTargets() {
        var like = Notification.postLike(EVENT, RECIPIENT, ACTOR, POST_ID, OCCURRED_AT);

        assertThat(Notification.postShare(EVENT, RECIPIENT, ACTOR, POST_ID, OCCURRED_AT).dedupKey())
                .isNotEqualTo(like.dedupKey());
        assertThat(Notification.postLike(EVENT, RECIPIENT, new ActorId(UUID.randomUUID()), POST_ID, OCCURRED_AT)
                .dedupKey()).isNotEqualTo(like.dedupKey());
        assertThat(Notification.postLike(EVENT, RECIPIENT, ACTOR, UUID.randomUUID(), OCCURRED_AT).dedupKey())
                .isNotEqualTo(like.dedupKey());
        assertThat(like.dedupKey()).hasSizeLessThanOrEqualTo(200);
    }

    private static NotificationTarget expectedTarget(NotificationType type) {
        return switch (type) {
            case FOLLOW -> NotificationTarget.none();
            case POST_LIKE, POST_SHARE -> NotificationTarget.post(POST_ID);
            case POST_COMMENT, COMMENT_LIKE -> NotificationTarget.comment(POST_ID, COMMENT_ID);
            case COMMENT_REPLY -> NotificationTarget.reply(POST_ID, COMMENT_ID, REPLIED_COMMENT_ID);
            case COLLAB_REQUEST, COLLAB_REQUEST_ACCEPTED, COLLAB_REQUEST_DECLINED ->
                    NotificationTarget.collab(COLLAB_ID);
        };
    }
}
