package com.app.notificationservice.notification.infrastructure.repository;

import java.time.Instant;
import java.util.UUID;
import java.util.function.Supplier;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

import com.app.notificationservice.TestcontainersConfiguration;
import com.app.notificationservice.notification.application.dto.RemovedNotifications;
import com.app.notificationservice.notification.application.repository.NotificationRepository;
import com.app.notificationservice.notification.domain.enums.NotificationType;
import com.app.notificationservice.notification.domain.model.Notification;
import com.app.notificationservice.notification.domain.model.NotificationRemoval;
import com.app.notificationservice.notification.domain.model.valueobj.ActorId;
import com.app.notificationservice.notification.domain.model.valueobj.NotificationGroupId;
import com.app.notificationservice.notification.domain.model.valueobj.NotificationTarget;
import com.app.notificationservice.notification.domain.model.valueobj.RecipientId;
import com.app.notificationservice.notification.domain.model.valueobj.SourceEventId;
import com.app.notificationservice.shared.testutil.NotificationIntegrationSeeder;

import static org.assertj.core.api.Assertions.assertThat;

@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class NotificationRepositoryIT {

    private static final UUID RECIPIENT_ID = UUID.randomUUID();
    private static final UUID ACTOR_ID = UUID.randomUUID();
    private static final UUID OTHER_USER_ID = UUID.randomUUID();
    private static final UUID POST_ID = UUID.randomUUID();
    private static final Instant OCCURRED_AT = Instant.parse("2026-12-01T10:00:00Z");

    @Autowired
    private NotificationRepository notificationRepository;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private TransactionTemplate transactionTemplate;

    private NotificationIntegrationSeeder seeder;

    @BeforeEach
    void setUp() {
        seeder = new NotificationIntegrationSeeder(jdbcTemplate);
        seeder.reset();
    }

    @Test
    void shouldInsertANotificationWithItsIdsAndNoGroupUntilItIsAssigned() {
        var notification = like(UUID.randomUUID(), RECIPIENT_ID, ACTOR_ID);

        var inserted = inTransaction(() -> notificationRepository.insertIfAbsent(notification));

        assertThat(inserted).isTrue();
        assertThat(seeder.notifications()).singleElement().satisfies(stored -> {
            assertThat(stored.id()).isEqualTo(notification.id().value());
            assertThat(stored.type()).isEqualTo(NotificationType.POST_LIKE);
            assertThat(stored.postId()).isEqualTo(POST_ID);
            assertThat(stored.commentId()).isNull();
            assertThat(stored.collabId()).isNull();
            assertThat(stored.createdAt()).isEqualTo(OCCURRED_AT);
            assertThat(stored.groupId()).isNull();
        });
    }

    @Test
    void shouldIgnoreASecondNotificationOfTheSameEventForTheSameRecipient() {
        var eventId = UUID.randomUUID();
        inTransaction(() -> notificationRepository.insertIfAbsent(like(eventId, RECIPIENT_ID, ACTOR_ID)));

        var sameEventOtherType = Notification.postShare(new SourceEventId(eventId), new RecipientId(RECIPIENT_ID),
                new ActorId(ACTOR_ID), POST_ID, OCCURRED_AT);
        var sameEventOtherRecipient = like(eventId, OTHER_USER_ID, ACTOR_ID);

        assertThat(inTransaction(() -> notificationRepository.insertIfAbsent(sameEventOtherType))).isFalse();
        assertThat(inTransaction(() -> notificationRepository.insertIfAbsent(sameEventOtherRecipient))).isTrue();
        assertThat(seeder.notifications()).hasSize(2);
    }

    @Test
    void shouldIgnoreTheSameActionOfTheSameActorOnTheSameTargetFromAnotherEvent() {
        inTransaction(() -> notificationRepository.insertIfAbsent(like(UUID.randomUUID(), RECIPIENT_ID, ACTOR_ID)));

        var redone = inTransaction(() -> notificationRepository.insertIfAbsent(
                like(UUID.randomUUID(), RECIPIENT_ID, ACTOR_ID)));
        var otherActor = inTransaction(() -> notificationRepository.insertIfAbsent(
                like(UUID.randomUUID(), RECIPIENT_ID, OTHER_USER_ID)));

        assertThat(redone).isFalse();
        assertThat(otherActor).isTrue();
    }

    @Test
    void shouldRemoveAFollowOnlyBetweenTheFollowerAndTheFollowed() {
        seeder.seedNotification(NotificationType.FOLLOW, RECIPIENT_ID, ACTOR_ID, NotificationTarget.none(), true);
        var otherFollower = seeder.seedNotification(NotificationType.FOLLOW, RECIPIENT_ID, OTHER_USER_ID,
                NotificationTarget.none(), false);
        var reverse = seeder.seedNotification(NotificationType.FOLLOW, ACTOR_ID, RECIPIENT_ID,
                NotificationTarget.none(), false);

        var follow = seeder.groupOf(seeder.notificationIds().getFirst());

        var removed = inTransaction(() -> notificationRepository.remove(
                NotificationRemoval.follow(ACTOR_ID, RECIPIENT_ID)));
        var removedAgain = inTransaction(() -> notificationRepository.remove(
                NotificationRemoval.follow(ACTOR_ID, RECIPIENT_ID)));

        assertThat(removed.count()).isEqualTo(1);
        assertThat(removed.groupIds()).containsExactly(new NotificationGroupId(follow.id()));
        assertThat(removedAgain).isEqualTo(RemovedNotifications.none());
        assertThat(seeder.notificationIds()).containsExactlyInAnyOrder(otherFollower, reverse);
    }

    @Test
    void shouldRemoveOnlyTheUndoneTypeOfTheActorOnThePost() {
        seeder.seedNotification(NotificationType.POST_LIKE, RECIPIENT_ID, ACTOR_ID, NotificationTarget.post(POST_ID),
                false);
        var share = seeder.seedNotification(NotificationType.POST_SHARE, RECIPIENT_ID, ACTOR_ID,
                NotificationTarget.post(POST_ID), false);

        var removed = inTransaction(() -> notificationRepository.remove(
                NotificationRemoval.postLike(ACTOR_ID, POST_ID)));

        assertThat(removed.count()).isEqualTo(1);
        assertThat(seeder.notificationIds()).containsExactly(share);
    }

    private static Notification like(UUID eventId, UUID recipientId, UUID actorId) {
        return Notification.postLike(new SourceEventId(eventId), new RecipientId(recipientId), new ActorId(actorId),
                POST_ID, OCCURRED_AT);
    }

    private <T> T inTransaction(Supplier<T> action) {
        return transactionTemplate.execute(status -> action.get());
    }
}
