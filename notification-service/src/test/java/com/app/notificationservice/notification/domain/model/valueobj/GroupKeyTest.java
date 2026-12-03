package com.app.notificationservice.notification.domain.model.valueobj;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import com.app.notificationservice.notification.domain.enums.NotificationType;
import com.app.notificationservice.notification.domain.exception.InvalidNotificationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GroupKeyTest {

    private static final NotificationId NOTIFICATION_ID = NotificationId.generate();
    private static final UUID POST_ID = UUID.randomUUID();
    private static final UUID COMMENT_ID = UUID.randomUUID();
    private static final UUID REPLIED_COMMENT_ID = UUID.randomUUID();
    private static final UUID COLLAB_ID = UUID.randomUUID();
    private static final Instant OCCURRED_AT = Instant.parse("2026-12-01T10:00:00Z");

    @ParameterizedTest
    @EnumSource(value = NotificationType.class, names = {"POST_LIKE", "POST_COMMENT", "POST_SHARE"})
    void shouldGroupThePostFamilyByPost(NotificationType type) {
        var target = type == NotificationType.POST_COMMENT
                ? NotificationTarget.comment(POST_ID, COMMENT_ID)
                : NotificationTarget.post(POST_ID);

        var key = GroupKey.of(type, NOTIFICATION_ID, target, OCCURRED_AT);

        assertThat(key.value()).isEqualTo("post:%s".formatted(POST_ID));
    }

    @Test
    void shouldGroupCommentsOfTheSamePostTogetherWhicheverCommentIsTheLatest() {
        var first = GroupKey.of(NotificationType.POST_COMMENT, NOTIFICATION_ID,
                NotificationTarget.comment(POST_ID, COMMENT_ID), OCCURRED_AT);
        var second = GroupKey.of(NotificationType.POST_COMMENT, NotificationId.generate(),
                NotificationTarget.comment(POST_ID, UUID.randomUUID()), OCCURRED_AT.plusSeconds(60));

        assertThat(second).isEqualTo(first);
    }

    @Test
    void shouldGroupRepliesByTheCommentTheyReplyToNotByTheReplyItself() {
        var key = GroupKey.of(NotificationType.COMMENT_REPLY, NOTIFICATION_ID,
                NotificationTarget.reply(POST_ID, COMMENT_ID, REPLIED_COMMENT_ID), OCCURRED_AT);
        var otherReplySameComment = GroupKey.of(NotificationType.COMMENT_REPLY, NotificationId.generate(),
                NotificationTarget.reply(POST_ID, UUID.randomUUID(), REPLIED_COMMENT_ID), OCCURRED_AT);

        assertThat(key.value()).isEqualTo("comment:%s".formatted(REPLIED_COMMENT_ID));
        assertThat(otherReplySameComment).isEqualTo(key);
    }

    @Test
    void shouldGroupCommentLikesByTheLikedComment() {
        var key = GroupKey.of(NotificationType.COMMENT_LIKE, NOTIFICATION_ID,
                NotificationTarget.comment(POST_ID, COMMENT_ID), OCCURRED_AT);

        assertThat(key.value()).isEqualTo("comment:%s".formatted(COMMENT_ID));
    }

    @Test
    void shouldGroupFollowsByTheUtcDayOfTheEvent() {
        var morning = GroupKey.of(NotificationType.FOLLOW, NOTIFICATION_ID, NotificationTarget.none(),
                Instant.parse("2026-12-01T00:00:00Z"));
        var lastMicrosecond = GroupKey.of(NotificationType.FOLLOW, NotificationId.generate(),
                NotificationTarget.none(), Instant.parse("2026-12-01T23:59:59.999999Z"));
        var nextDay = GroupKey.of(NotificationType.FOLLOW, NotificationId.generate(), NotificationTarget.none(),
                Instant.parse("2026-12-02T00:00:00Z"));

        assertThat(morning.value()).isEqualTo("day:2026-12-01");
        assertThat(lastMicrosecond).isEqualTo(morning);
        assertThat(nextDay.value()).isEqualTo("day:2026-12-02");
    }

    @Test
    void shouldUseTheUtcDayEvenWhenTheEventWasLateEveningInAnotherTimeZone() {
        var lateEveningInNewYork = Instant.parse("2026-12-01T23:30:00-05:00");

        var key = GroupKey.of(NotificationType.FOLLOW, NOTIFICATION_ID, NotificationTarget.none(),
                lateEveningInNewYork);

        assertThat(key.value()).isEqualTo("day:2026-12-02");
    }

    @ParameterizedTest
    @EnumSource(value = NotificationType.class,
            names = {"COLLAB_REQUEST", "COLLAB_REQUEST_ACCEPTED", "COLLAB_REQUEST_DECLINED"})
    void shouldNeverGroupCollabNotifications(NotificationType type) {
        var otherId = NotificationId.generate();

        var key = GroupKey.of(type, NOTIFICATION_ID, NotificationTarget.collab(COLLAB_ID), OCCURRED_AT);
        var sameCollabOtherNotification = GroupKey.of(type, otherId, NotificationTarget.collab(COLLAB_ID),
                OCCURRED_AT);

        assertThat(key.value()).isEqualTo("notification:%s".formatted(NOTIFICATION_ID.value()));
        assertThat(sameCollabOtherNotification).isNotEqualTo(key);
    }

    @ParameterizedTest
    @EnumSource(NotificationType.class)
    void shouldFitTheColumnForEveryType(NotificationType type) {
        var target = new NotificationTarget(POST_ID, COMMENT_ID, COLLAB_ID, REPLIED_COMMENT_ID);

        var key = GroupKey.of(type, NOTIFICATION_ID, target, OCCURRED_AT);

        assertThat(key.value()).isNotBlank().hasSizeLessThanOrEqualTo(GroupKey.MAX_LENGTH);
    }

    @Test
    void shouldRejectAMissingTargetIdOfTheType() {
        assertThatThrownBy(() -> GroupKey.of(NotificationType.POST_LIKE, NOTIFICATION_ID, NotificationTarget.none(),
                OCCURRED_AT)).isInstanceOf(InvalidNotificationException.class).hasMessageContaining("postId");
        assertThatThrownBy(() -> GroupKey.of(NotificationType.COMMENT_REPLY, NOTIFICATION_ID,
                NotificationTarget.comment(POST_ID, COMMENT_ID), OCCURRED_AT))
                .isInstanceOf(InvalidNotificationException.class).hasMessageContaining("repliedCommentId");
        assertThatThrownBy(() -> GroupKey.of(NotificationType.COMMENT_LIKE, NOTIFICATION_ID,
                NotificationTarget.post(POST_ID), OCCURRED_AT))
                .isInstanceOf(InvalidNotificationException.class).hasMessageContaining("commentId");
        assertThatThrownBy(() -> GroupKey.of(NotificationType.FOLLOW, NOTIFICATION_ID, NotificationTarget.none(),
                null)).isInstanceOf(InvalidNotificationException.class).hasMessageContaining("occurredAt");
        assertThatThrownBy(() -> GroupKey.of(NotificationType.COLLAB_REQUEST, null,
                NotificationTarget.collab(COLLAB_ID), OCCURRED_AT))
                .isInstanceOf(InvalidNotificationException.class).hasMessageContaining("notification id");
    }

    @Test
    void shouldRejectAMissingTypeOrTarget() {
        assertThatThrownBy(() -> GroupKey.of(null, NOTIFICATION_ID, NotificationTarget.none(), OCCURRED_AT))
                .isInstanceOf(InvalidNotificationException.class);
        assertThatThrownBy(() -> GroupKey.of(NotificationType.FOLLOW, NOTIFICATION_ID, null, OCCURRED_AT))
                .isInstanceOf(InvalidNotificationException.class);
    }

    @Test
    void shouldRejectABlankOrTooLongValue() {
        assertThatThrownBy(() -> new GroupKey(null)).isInstanceOf(InvalidNotificationException.class);
        assertThatThrownBy(() -> new GroupKey(" ")).isInstanceOf(InvalidNotificationException.class);
        assertThatThrownBy(() -> new GroupKey("x".repeat(GroupKey.MAX_LENGTH + 1)))
                .isInstanceOf(InvalidNotificationException.class);
    }
}
