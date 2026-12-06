package com.app.notificationservice.notification.application.usecase;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.app.notificationservice.notification.application.commands.CreateFollowNotificationCommand;
import com.app.notificationservice.notification.domain.enums.NotificationType;
import com.app.notificationservice.notification.domain.model.valueobj.NotificationTarget;
import com.app.notificationservice.notification.testutil.NotificationUseCaseTestSupport;
import com.app.notificationservice.user.domain.model.UserAccountStatus;

import static org.assertj.core.api.Assertions.assertThat;

class CreateFollowNotificationUseCaseTest {

    private static final UUID FOLLOWER_ID = UUID.randomUUID();
    private static final UUID FOLLOWED_ID = UUID.randomUUID();

    private NotificationUseCaseTestSupport support;
    private CreateFollowNotificationUseCase useCase;

    @BeforeEach
    void setUp() {
        support = new NotificationUseCaseTestSupport();
        useCase = new CreateFollowNotificationUseCase(support.createNotificationUseCase);
    }

    @Test
    void shouldNotifyTheFollowedUserFromTheFollower() {
        assertThat(useCase.create(command(FOLLOWER_ID, FOLLOWED_ID))).isTrue();

        assertThat(support.insertedNotifications()).singleElement().satisfies(notification -> {
            assertThat(notification.type()).isEqualTo(NotificationType.FOLLOW);
            assertThat(notification.recipientId().value()).isEqualTo(FOLLOWED_ID);
            assertThat(notification.actorId().value()).isEqualTo(FOLLOWER_ID);
            assertThat(notification.target()).isEqualTo(NotificationTarget.none());
        });
    }

    @Test
    void shouldSkipABlockedPairOrAnInactiveRecipient() {
        support.givenBlocked(FOLLOWER_ID, FOLLOWED_ID);
        assertThat(useCase.create(command(FOLLOWER_ID, FOLLOWED_ID))).isFalse();

        var otherFollowed = UUID.randomUUID();
        support.givenStatus(otherFollowed, UserAccountStatus.DELETED);
        assertThat(useCase.create(command(FOLLOWER_ID, otherFollowed))).isFalse();

        assertThat(support.insertedNotifications()).isEmpty();
    }

    @Test
    void shouldSkipSelf() {
        assertThat(useCase.create(command(FOLLOWER_ID, FOLLOWER_ID))).isFalse();
        assertThat(support.insertedNotifications()).isEmpty();
    }

    private static CreateFollowNotificationCommand command(UUID followerId, UUID followedId) {
        return new CreateFollowNotificationCommand(UUID.randomUUID(), UUID.randomUUID(), Instant.now(), followerId,
                followedId);
    }
}
