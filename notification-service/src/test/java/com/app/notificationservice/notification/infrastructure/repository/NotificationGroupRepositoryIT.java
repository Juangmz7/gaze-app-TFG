package com.app.notificationservice.notification.infrastructure.repository;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;

import com.app.notificationservice.TestcontainersConfiguration;
import com.app.notificationservice.notification.application.commands.CreateNotificationCommand;
import com.app.notificationservice.notification.application.commands.RemoveNotificationsCommand;
import com.app.notificationservice.notification.application.repository.NotificationGroupRepository;
import com.app.notificationservice.notification.application.usecase.CreateNotificationUseCase;
import com.app.notificationservice.notification.application.usecase.RemoveNotificationsUseCase;
import com.app.notificationservice.notification.domain.enums.NotificationCategory;
import com.app.notificationservice.notification.domain.enums.NotificationType;
import com.app.notificationservice.notification.domain.model.Notification;
import com.app.notificationservice.notification.domain.model.NotificationRemoval;
import com.app.notificationservice.notification.domain.model.valueobj.ActorId;
import com.app.notificationservice.notification.domain.model.valueobj.NotificationGroupId;
import com.app.notificationservice.notification.domain.model.valueobj.NotificationTarget;
import com.app.notificationservice.notification.domain.model.valueobj.RecipientId;
import com.app.notificationservice.notification.domain.model.valueobj.SourceEventId;
import com.app.notificationservice.shared.testutil.NotificationIntegrationSeeder;
import com.app.notificationservice.shared.testutil.StoredNotificationGroup;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.awaitility.Awaitility.await;

/**
 * The inbox projection against PostgreSQL, through the real create / remove use cases (their transaction
 * is the one the listeners open): upsert + recompute, removal recompute and empty-group deletion, and
 * concurrent consumers on the same group.
 */
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class NotificationGroupRepositoryIT {

    private static final Duration TIMEOUT = Duration.ofSeconds(20);
    private static final UUID RECIPIENT_ID = UUID.randomUUID();
    private static final UUID ACTOR_A = UUID.randomUUID();
    private static final UUID ACTOR_B = UUID.randomUUID();
    private static final UUID ACTOR_C = UUID.randomUUID();
    private static final UUID ACTOR_D = UUID.randomUUID();
    private static final UUID POST_ID = UUID.randomUUID();
    private static final Instant T0 = Instant.parse("2026-12-01T10:00:00Z");

    @Autowired
    private CreateNotificationUseCase createNotificationUseCase;
    @Autowired
    private RemoveNotificationsUseCase removeNotificationsUseCase;
    @Autowired
    private NotificationGroupRepository notificationGroupRepository;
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
    void shouldAggregateThreeLikesIntoOneUnreadItemWithTheLatestActorAndTheCount() {
        like(ACTOR_A, T0);
        like(ACTOR_B, T0.plusSeconds(10));
        like(ACTOR_C, T0.plusSeconds(20));

        assertThat(seeder.groups()).singleElement().satisfies(group -> {
            assertThat(group.recipientId()).isEqualTo(RECIPIENT_ID);
            assertThat(group.type()).isEqualTo(NotificationType.POST_LIKE);
            assertThat(group.category()).isEqualTo(NotificationCategory.LIKES);
            assertThat(group.groupKey()).isEqualTo("post:%s".formatted(POST_ID));
            assertThat(group.postId()).isEqualTo(POST_ID);
            assertThat(group.commentId()).isNull();
            assertThat(group.latestActorId()).isEqualTo(ACTOR_C);
            assertThat(group.actorCount()).isEqualTo(3);
            assertThat(group.lastActivityAt()).isEqualTo(T0.plusSeconds(20));
            assertThat(group.unread()).isTrue();
        });
        var groupId = seeder.groups().getFirst().id();
        assertThat(seeder.notifications()).hasSize(3)
                .allSatisfy(notification -> assertThat(notification.groupId()).isEqualTo(groupId));
    }

    @Test
    void shouldReopenAReadItemAndMoveItForwardOnANewActivity() {
        like(ACTOR_A, T0);
        like(ACTOR_B, T0.plusSeconds(10));
        like(ACTOR_C, T0.plusSeconds(20));
        seeder.markGroupRead(onlyGroup().id(), T0.plusSeconds(30));

        var latestNotification = like(ACTOR_D, T0.plusSeconds(40));

        assertThat(onlyGroup()).satisfies(group -> {
            assertThat(group.unread()).isTrue();
            assertThat(group.latestActorId()).isEqualTo(ACTOR_D);
            assertThat(group.latestNotificationId()).isEqualTo(latestNotification);
            assertThat(group.actorCount()).isEqualTo(4);
            assertThat(group.lastActivityAt()).isEqualTo(T0.plusSeconds(40));
        });
    }

    @Test
    void shouldGoBackToTheRemainingLikesOnUndoKeepTheReadStateAndDeleteTheEmptyItem() {
        like(ACTOR_A, T0);
        like(ACTOR_B, T0.plusSeconds(10));
        like(ACTOR_C, T0.plusSeconds(20));
        var readAt = T0.plusSeconds(30);
        seeder.markGroupRead(onlyGroup().id(), readAt);

        unlike(ACTOR_C);

        assertThat(onlyGroup()).satisfies(group -> {
            assertThat(group.actorCount()).isEqualTo(2);
            assertThat(group.latestActorId()).isEqualTo(ACTOR_B);
            assertThat(group.lastActivityAt()).isEqualTo(T0.plusSeconds(10));
            assertThat(group.readAt()).isEqualTo(readAt);
        });

        unlike(ACTOR_A);
        unlike(ACTOR_B);

        assertThat(seeder.groups()).isEmpty();
        assertThat(seeder.notifications()).isEmpty();
    }

    @Test
    void shouldCountACommenterOnceAndPointTheItemAtTheLatestComment() {
        var firstComment = UUID.randomUUID();
        var secondComment = UUID.randomUUID();

        create(NotificationType.POST_COMMENT, ACTOR_A, NotificationTarget.comment(POST_ID, firstComment), T0);
        create(NotificationType.POST_COMMENT, ACTOR_A, NotificationTarget.comment(POST_ID, secondComment),
                T0.plusSeconds(10));

        assertThat(seeder.notifications()).hasSize(2);
        assertThat(onlyGroup()).satisfies(group -> {
            assertThat(group.type()).isEqualTo(NotificationType.POST_COMMENT);
            assertThat(group.actorCount()).isEqualTo(1);
            assertThat(group.commentId()).isEqualTo(secondComment);
            assertThat(group.postId()).isEqualTo(POST_ID);
        });
    }

    @Test
    void shouldKeepLikesAndCommentsOnTheSamePostInTwoItems() {
        like(ACTOR_A, T0);
        create(NotificationType.POST_COMMENT, ACTOR_B, NotificationTarget.comment(POST_ID, UUID.randomUUID()),
                T0.plusSeconds(10));
        create(NotificationType.POST_SHARE, ACTOR_C, NotificationTarget.post(POST_ID), T0.plusSeconds(20));

        assertThat(seeder.groups())
                .extracting(StoredNotificationGroup::type, StoredNotificationGroup::groupKey,
                        StoredNotificationGroup::actorCount)
                .containsExactly(
                        tuple(NotificationType.POST_SHARE, "post:%s".formatted(POST_ID), 1),
                        tuple(NotificationType.POST_COMMENT, "post:%s".formatted(POST_ID), 1),
                        tuple(NotificationType.POST_LIKE, "post:%s".formatted(POST_ID), 1));
    }

    @Test
    void shouldKeepEveryCollabRequestOfTheSameCollabAsItsOwnItem() {
        var collabId = UUID.randomUUID();

        var first = create(NotificationType.COLLAB_REQUEST, ACTOR_A, NotificationTarget.collab(collabId), T0);
        var second = create(NotificationType.COLLAB_REQUEST, ACTOR_B, NotificationTarget.collab(collabId),
                T0.plusSeconds(10));

        assertThat(seeder.groups())
                .extracting(StoredNotificationGroup::latestNotificationId, StoredNotificationGroup::groupKey,
                        StoredNotificationGroup::collabId, StoredNotificationGroup::actorCount)
                .containsExactly(
                        tuple(second, "notification:%s".formatted(second), collabId, 1),
                        tuple(first, "notification:%s".formatted(first), collabId, 1));
    }

    @Test
    void shouldGroupRepliesToTheSameCommentAndFollowsOfTheSameUtcDay() {
        var repliedComment = UUID.randomUUID();
        var latestReply = UUID.randomUUID();
        create(NotificationType.COMMENT_REPLY, ACTOR_A,
                NotificationTarget.reply(POST_ID, UUID.randomUUID(), repliedComment), T0);
        create(NotificationType.COMMENT_REPLY, ACTOR_B,
                NotificationTarget.reply(POST_ID, latestReply, repliedComment), T0.plusSeconds(10));
        create(NotificationType.FOLLOW, ACTOR_A, NotificationTarget.none(), Instant.parse("2026-12-01T00:00:01Z"));
        create(NotificationType.FOLLOW, ACTOR_B, NotificationTarget.none(), Instant.parse("2026-12-01T23:59:59Z"));
        create(NotificationType.FOLLOW, ACTOR_C, NotificationTarget.none(), Instant.parse("2026-12-02T00:00:01Z"));

        assertThat(seeder.groups())
                .extracting(StoredNotificationGroup::type, StoredNotificationGroup::groupKey,
                        StoredNotificationGroup::actorCount, StoredNotificationGroup::commentId)
                .containsExactlyInAnyOrder(
                        tuple(NotificationType.COMMENT_REPLY, "comment:%s".formatted(repliedComment), 2, latestReply),
                        tuple(NotificationType.FOLLOW, "day:2026-12-01", 2, null),
                        tuple(NotificationType.FOLLOW, "day:2026-12-02", 1, null));
    }

    @Test
    void shouldCountALateEventWithoutMakingItTheLatestNorMovingTheActivityBack() {
        like(ACTOR_A, T0.plusSeconds(10));
        like(ACTOR_B, T0.plusSeconds(20));

        like(ACTOR_C, T0);

        assertThat(onlyGroup()).satisfies(group -> {
            assertThat(group.actorCount()).isEqualTo(3);
            assertThat(group.latestActorId()).isEqualTo(ACTOR_B);
            assertThat(group.lastActivityAt()).isEqualTo(T0.plusSeconds(20));
        });
    }

    @Test
    void shouldBreakATieOnTheActivityTimeWithTheHighestNotificationId() {
        var first = like(ACTOR_A, T0);
        var second = like(ACTOR_B, T0);

        var expectedLatest = first.toString().compareTo(second.toString()) > 0 ? first : second;
        assertThat(onlyGroup().latestNotificationId()).isEqualTo(expectedLatest);
    }

    @Test
    void shouldRecomputeEveryGroupOfASetBasedRemovalAndDeleteOnlyTheEmptyOnes() {
        var otherPost = UUID.randomUUID();
        like(ACTOR_A, T0);
        like(ACTOR_B, T0.plusSeconds(10));
        create(NotificationType.POST_LIKE, ACTOR_A, NotificationTarget.post(otherPost), T0.plusSeconds(20));
        create(NotificationType.FOLLOW, ACTOR_A, NotificationTarget.none(), T0.plusSeconds(30));
        var followOfA = onlyGroupOfType(NotificationType.FOLLOW);

        var removed = removeNotificationsUseCase.remove(new RemoveNotificationsCommand(UUID.randomUUID(),
                UUID.randomUUID(), NotificationRemoval.betweenUsers(ACTOR_A, RECIPIENT_ID)));

        assertThat(removed).isEqualTo(3);
        assertThat(seeder.groups()).singleElement().satisfies(group -> {
            assertThat(group.groupKey()).isEqualTo("post:%s".formatted(POST_ID));
            assertThat(group.actorCount()).isEqualTo(1);
            assertThat(group.latestActorId()).isEqualTo(ACTOR_B);
        });
        assertThat(seeder.groups()).noneMatch(group -> group.id().equals(followOfA.id()));
    }

    @Test
    void shouldReturnTheSameGroupForTheSameKeyAndADifferentOneForAnotherRecipient() {
        var first = notification(RECIPIENT_ID, ACTOR_A, T0);
        var second = notification(RECIPIENT_ID, ACTOR_B, T0.plusSeconds(10));
        var otherRecipient = notification(UUID.randomUUID(), ACTOR_A, T0);

        var ids = transactionTemplate.execute(status -> List.of(
                notificationGroupRepository.upsertFor(first),
                notificationGroupRepository.upsertFor(second),
                notificationGroupRepository.upsertFor(otherRecipient)));

        assertThat(ids).isNotNull();
        assertThat(ids.get(1)).isEqualTo(ids.get(0));
        assertThat(ids.get(2)).isNotEqualTo(ids.get(0));
        assertThat(seeder.count("notification_groups")).isEqualTo(2);
    }

    @Test
    void shouldRefuseToWriteAGroupOutsideTheCallersTransaction() {
        var notification = notification(RECIPIENT_ID, ACTOR_A, T0);

        assertThatThrownBy(() -> notificationGroupRepository.upsertFor(notification))
                .isInstanceOf(IllegalTransactionStateException.class);
        assertThatThrownBy(() -> notificationGroupRepository.recomputeAfterRemoval(
                Set.of(new NotificationGroupId(UUID.randomUUID()))))
                .isInstanceOf(IllegalTransactionStateException.class);
    }

    @Test
    void shouldCountBothLikesWhenASecondConsumerWaitsOnTheGroupLockOfTheFirst() throws Exception {
        like(ACTOR_A, T0);
        var firstHoldsTheLock = new CountDownLatch(1);
        var releaseFirst = new CountDownLatch(1);

        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = CompletableFuture.runAsync(() -> transactionTemplate.executeWithoutResult(status -> {
                like(ACTOR_B, T0.plusSeconds(20));
                firstHoldsTheLock.countDown();
                awaitLatch(releaseFirst);
            }), executor);
            awaitLatch(firstHoldsTheLock);
            var olderEventCommittedLast = CompletableFuture.runAsync(() -> like(ACTOR_C, T0.plusSeconds(10)),
                    executor);
            await().atMost(TIMEOUT).until(this::someoneWaitsOnALock);

            releaseFirst.countDown();
            CompletableFuture.allOf(first, olderEventCommittedLast).get(TIMEOUT.toSeconds(), TimeUnit.SECONDS);
        }

        assertThat(onlyGroup()).satisfies(group -> {
            assertThat(group.actorCount()).isEqualTo(3);
            assertThat(group.latestActorId()).isEqualTo(ACTOR_B);
            assertThat(group.lastActivityAt()).isEqualTo(T0.plusSeconds(20));
        });
    }

    @Test
    void shouldConvergeWhenAnUndoWaitsOnTheGroupLockOfANewLike() throws Exception {
        like(ACTOR_A, T0);
        like(ACTOR_B, T0.plusSeconds(10));
        var likeHoldsTheLock = new CountDownLatch(1);
        var releaseLike = new CountDownLatch(1);

        try (var executor = Executors.newFixedThreadPool(2)) {
            var newLike = CompletableFuture.runAsync(() -> transactionTemplate.executeWithoutResult(status -> {
                like(ACTOR_D, T0.plusSeconds(20));
                likeHoldsTheLock.countDown();
                awaitLatch(releaseLike);
            }), executor);
            awaitLatch(likeHoldsTheLock);
            var undo = CompletableFuture.runAsync(() -> unlike(ACTOR_B), executor);
            await().atMost(TIMEOUT).until(this::someoneWaitsOnALock);

            releaseLike.countDown();
            CompletableFuture.allOf(newLike, undo).get(TIMEOUT.toSeconds(), TimeUnit.SECONDS);
        }

        assertThat(onlyGroup()).satisfies(group -> {
            assertThat(group.actorCount()).isEqualTo(2);
            assertThat(group.latestActorId()).isEqualTo(ACTOR_D);
        });
    }

    @Test
    void shouldEndWithTheRightCountAndLatestActorAfterManyConcurrentLikes() throws Exception {
        var consumers = 8;
        var barrier = new CyclicBarrier(consumers);
        var actors = new ArrayList<UUID>();
        for (var i = 0; i < consumers; i++) {
            actors.add(UUID.randomUUID());
        }

        try (var executor = Executors.newFixedThreadPool(consumers)) {
            var futures = new ArrayList<CompletableFuture<Void>>();
            for (var i = 0; i < consumers; i++) {
                var actor = actors.get(i);
                var occurredAt = T0.plusSeconds(i);
                futures.add(CompletableFuture.runAsync(() -> {
                    awaitBarrier(barrier);
                    like(actor, occurredAt);
                }, executor));
            }
            CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new))
                    .get(TIMEOUT.toSeconds(), TimeUnit.SECONDS);
        }

        assertThat(onlyGroup()).satisfies(group -> {
            assertThat(group.actorCount()).isEqualTo(consumers);
            assertThat(group.latestActorId()).isEqualTo(actors.getLast());
            assertThat(group.lastActivityAt()).isEqualTo(T0.plusSeconds(consumers - 1));
        });
    }

    private UUID like(UUID actorId, Instant occurredAt) {
        return create(NotificationType.POST_LIKE, actorId, NotificationTarget.post(POST_ID), occurredAt);
    }

    private void unlike(UUID actorId) {
        removeNotificationsUseCase.remove(new RemoveNotificationsCommand(UUID.randomUUID(), UUID.randomUUID(),
                NotificationRemoval.postLike(actorId, POST_ID)));
    }

    /** Creates through the use case and returns the id of the stored notification. */
    private UUID create(NotificationType type, UUID actorId, NotificationTarget target, Instant occurredAt) {
        var eventId = UUID.randomUUID();
        var created = createNotificationUseCase.create(new CreateNotificationCommand(eventId, UUID.randomUUID(),
                occurredAt, type, RECIPIENT_ID, actorId, target));
        assertThat(created).isTrue();
        return jdbcTemplate.queryForObject("SELECT id FROM notifications WHERE source_event_id = ?", UUID.class,
                eventId);
    }

    private static Notification notification(UUID recipientId, UUID actorId, Instant occurredAt) {
        return Notification.postLike(new SourceEventId(UUID.randomUUID()), new RecipientId(recipientId),
                new ActorId(actorId), POST_ID, occurredAt);
    }

    private StoredNotificationGroup onlyGroup() {
        var groups = seeder.groups();
        assertThat(groups).hasSize(1);
        return groups.getFirst();
    }

    private StoredNotificationGroup onlyGroupOfType(NotificationType type) {
        return seeder.groups().stream().filter(group -> group.type() == type).findFirst().orElseThrow();
    }

    private boolean someoneWaitsOnALock() {
        var waiting = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM pg_stat_activity
                 WHERE datname = current_database() AND wait_event_type = 'Lock'
                """, Integer.class);
        return waiting != null && waiting > 0;
    }

    private static void awaitLatch(CountDownLatch latch) {
        try {
            if (!latch.await(TIMEOUT.toSeconds(), TimeUnit.SECONDS)) {
                throw new IllegalStateException("Timed out waiting for the other transaction");
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(exception);
        }
    }

    private static void awaitBarrier(CyclicBarrier barrier) {
        try {
            barrier.await(TIMEOUT.toSeconds(), TimeUnit.SECONDS);
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }
}
