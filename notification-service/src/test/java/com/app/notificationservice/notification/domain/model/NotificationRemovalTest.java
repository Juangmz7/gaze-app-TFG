package com.app.notificationservice.notification.domain.model;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.app.notificationservice.notification.domain.enums.NotificationType;
import com.app.notificationservice.notification.domain.exception.InvalidNotificationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class NotificationRemovalTest {

    private static final UUID ACTOR_ID = UUID.randomUUID();
    private static final UUID TARGET_ID = UUID.randomUUID();

    @Test
    void shouldRemoveTheNotificationOfEachUndoneActionByItsType() {
        assertThat(NotificationRemoval.postLike(ACTOR_ID, TARGET_ID))
                .isEqualTo(new NotificationRemoval.ByActorOnPost(NotificationType.POST_LIKE, ACTOR_ID, TARGET_ID));
        assertThat(NotificationRemoval.postShare(ACTOR_ID, TARGET_ID))
                .isEqualTo(new NotificationRemoval.ByActorOnPost(NotificationType.POST_SHARE, ACTOR_ID, TARGET_ID));
        assertThat(NotificationRemoval.commentLike(ACTOR_ID, TARGET_ID)).isEqualTo(
                new NotificationRemoval.ByActorOnComment(NotificationType.COMMENT_LIKE, ACTOR_ID, TARGET_ID));
        assertThat(NotificationRemoval.collabRequest(ACTOR_ID, TARGET_ID)).isEqualTo(
                new NotificationRemoval.ByActorOnCollab(NotificationType.COLLAB_REQUEST, ACTOR_ID, TARGET_ID));
        assertThat(NotificationRemoval.follow(ACTOR_ID, TARGET_ID)).isEqualTo(
                new NotificationRemoval.ByActorToRecipient(NotificationType.FOLLOW, ACTOR_ID, TARGET_ID));
    }

    @Test
    void shouldRejectIncompleteCriteria() {
        assertThatThrownBy(() -> NotificationRemoval.postLike(null, TARGET_ID))
                .isInstanceOf(InvalidNotificationException.class);
        assertThatThrownBy(() -> NotificationRemoval.post(null)).isInstanceOf(InvalidNotificationException.class);
        assertThatThrownBy(() -> NotificationRemoval.betweenUsers(ACTOR_ID, null))
                .isInstanceOf(InvalidNotificationException.class);
    }
}
