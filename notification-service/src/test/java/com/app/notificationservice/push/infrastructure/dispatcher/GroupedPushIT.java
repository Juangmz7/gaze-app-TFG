package com.app.notificationservice.push.infrastructure.dispatcher;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import com.app.notificationservice.TestcontainersConfiguration;
import com.app.notificationservice.device.domain.enums.DevicePlatform;
import com.app.notificationservice.device.testutil.DeviceTokenMother;
import com.app.notificationservice.notification.application.commands.CreateNotificationCommand;
import com.app.notificationservice.notification.application.commands.MarkNotificationsReadCommand;
import com.app.notificationservice.notification.application.commands.RemoveNotificationsCommand;
import com.app.notificationservice.notification.application.usecase.CreateNotificationUseCase;
import com.app.notificationservice.notification.application.usecase.MarkNotificationsReadUseCase;
import com.app.notificationservice.notification.application.usecase.RemoveNotificationsUseCase;
import com.app.notificationservice.notification.domain.enums.NotificationType;
import com.app.notificationservice.notification.domain.model.NotificationRemoval;
import com.app.notificationservice.notification.domain.model.valueobj.NotificationIds;
import com.app.notificationservice.notification.domain.model.valueobj.NotificationTarget;
import com.app.notificationservice.notification.domain.model.valueobj.RecipientId;
import com.app.notificationservice.push.application.port.PushMessage;
import com.app.notificationservice.push.application.port.PushSendResult;
import com.app.notificationservice.push.domain.enums.PushDeliveryStatus;
import com.app.notificationservice.push.infrastructure.config.PushProperties;
import com.app.notificationservice.push.testutil.FakePushNotificationSender;
import com.app.notificationservice.push.testutil.PushTestConfiguration;
import com.app.notificationservice.shared.testutil.ControllableClock;
import com.app.notificationservice.shared.testutil.NotificationIntegrationSeeder;
import com.app.notificationservice.shared.testutil.StoredPushDelivery;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.awaitility.Awaitility.await;

/**
 * Grouped and debounced push end to end, with the fake sender and the controllable clock (no sleeping): the
 * leading edge goes through the immediate dispatcher, the trailing push through the scheduled one, which the
 * tests run after moving the clock. Default grouping: quiet period 30 s, max wait 2 min, cooldown 1 min.
 */
@ActiveProfiles("test")
@Import({TestcontainersConfiguration.class, PushTestConfiguration.class})
@SpringBootTest
class GroupedPushIT {

    private static final Duration TIMEOUT = Duration.ofSeconds(20);
    private static final Instant T0 = Instant.parse("2026-12-03T10:00:00Z");
    private static final List<String> NAMES = List.of("alice", "bob", "carol", "dave", "erin");

    @Autowired
    private FakePushNotificationSender fakeSender;
    @Autowired
    private ControllableClock clock;
    @Autowired
    private CreateNotificationUseCase createNotificationUseCase;
    @Autowired
    private RemoveNotificationsUseCase removeNotificationsUseCase;
    @Autowired
    private MarkNotificationsReadUseCase markNotificationsReadUseCase;
    @Autowired
    private PushDeliveryDispatcher pushDeliveryDispatcher;
    @Autowired
    private PushProperties pushProperties;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    private NotificationIntegrationSeeder seeder;
    private UUID recipientId;
    private UUID postId;
    private List<UUID> actors;
    private Duration quietPeriod;
    private Duration maxWait;
    private Duration cooldown;

    @BeforeEach
    void setUp() {
        seeder = new NotificationIntegrationSeeder(jdbcTemplate);
        seeder.reset();
        fakeSender.reset();
        clock.set(T0);
        recipientId = UUID.randomUUID();
        postId = UUID.randomUUID();
        seeder.seedPost(postId, recipientId);
        actors = new ArrayList<>();
        for (var name : NAMES) {
            var actor = UUID.randomUUID();
            seeder.seedUser(actor, name, "ACCEPTED");
            actors.add(actor);
        }
        var grouping = pushProperties.getGrouping();
        quietPeriod = grouping.getQuietPeriod();
        maxWait = grouping.getMaxWait();
        cooldown = grouping.getCooldown();
    }

    @AfterEach
    void tearDown() {
        clock.reset();
    }

    @Test
    void shouldPushTheFirstLikeAtOnceAndCoalesceTheRestOfTheBurstIntoOneTrailingPushThatReplacesIt() {
        seedPhone();

        like(0, T0);
        awaitSent(1);
        like(1, T0.plusSeconds(2));
        like(2, T0.plusSeconds(5));
        like(3, T0.plusSeconds(7));
        like(4, T0.plusSeconds(10));

        var groupId = groupOfThePost();
        assertThat(pending()).singleElement().satisfies(delivery -> {
            assertThat(delivery.firstPendingAt()).isEqualTo(T0.plusSeconds(2));
            assertThat(delivery.nextAttemptAt()).as("max(last push + cooldown, last like + quiet period)")
                    .isEqualTo(max(T0.plus(cooldown), T0.plusSeconds(10).plus(quietPeriod)));
        });
        dispatchAt(T0.plus(cooldown).minusSeconds(1));
        assertThat(fakeSender.sent()).hasSize(1);

        dispatchAt(T0.plus(cooldown));
        dispatchAt(T0.plus(Duration.ofMinutes(10)));

        assertThat(fakeSender.messages()).hasSize(2);
        var first = fakeSender.messages().get(0);
        var trailing = fakeSender.messages().get(1);
        assertThat(first.title()).isEqualTo("New like");
        assertThat(first.body()).isEqualTo("alice liked your post");
        assertThat(trailing.title()).isEqualTo("New likes");
        assertThat(trailing.body()).isEqualTo("erin and 4 others liked your post");
        assertThat(trailing.collapseKey()).isEqualTo(first.collapseKey()).isEqualTo("group:" + groupId);
        assertThat(trailing.data())
                .containsEntry("notificationId", groupId.toString())
                .containsEntry("actorId", actors.get(4).toString())
                .containsEntry("actorCount", "5")
                .containsEntry("lastActivityAt", T0.plusSeconds(10).toString());
        assertThat(seeder.groups()).singleElement()
                .satisfies(group -> assertThat(group.lastPushedAt()).isEqualTo(T0.plus(cooldown)));
        assertThat(seeder.pushDeliveries()).extracting(StoredPushDelivery::status)
                .containsOnly(PushDeliveryStatus.SENT);
    }

    @Test
    void shouldSendASingleLikeAtOnceAndNoTrailingPush() {
        seedPhone();

        like(0, T0);
        awaitSent(1);
        dispatchAt(T0.plus(Duration.ofMinutes(10)));

        assertThat(fakeSender.messages()).singleElement()
                .satisfies(message -> assertThat(message.body()).isEqualTo("alice liked your post"));
        assertThat(seeder.pushDeliveries()).singleElement().satisfies(delivery -> {
            assertThat(delivery.status()).isEqualTo(PushDeliveryStatus.SENT);
            assertThat(delivery.sentAt()).isEqualTo(T0);
        });
    }

    @Test
    void shouldPushAContinuousStreamOfLikesAboutEveryMaxWaitNeitherOncePerLikeNorNever() {
        seedPhone();
        var likers = new ArrayList<UUID>();
        for (int i = 0; i < 60; i++) {
            likers.add(UUID.randomUUID());
        }

        for (int i = 0; i < likers.size(); i++) {
            var at = T0.plusSeconds(10L * i);
            clock.set(at);
            create(NotificationType.POST_LIKE, likers.get(i), NotificationTarget.post(postId), at);
            dispatchAt(at);
        }
        for (var at = T0.plus(Duration.ofMinutes(10)); !at.isAfter(T0.plus(Duration.ofMinutes(15)));
                at = at.plusSeconds(10)) {
            dispatchAt(at);
        }

        var sentAt = seeder.pushDeliveries().stream()
                .filter(delivery -> delivery.status() == PushDeliveryStatus.SENT)
                .map(StoredPushDelivery::sentAt).sorted().toList();
        assertThat(sentAt).hasSizeBetween(5, 7).first().isEqualTo(T0);
        for (int i = 1; i < sentAt.size(); i++) {
            assertThat(Duration.between(sentAt.get(i - 1), sentAt.get(i)))
                    .isGreaterThanOrEqualTo(cooldown)
                    .isLessThanOrEqualTo(maxWait.plusSeconds(20));
        }
        assertThat(fakeSender.messages().getLast().body()).isEqualTo("Someone and 59 others liked your post");
    }

    @Test
    void shouldSkipTheTrailingPushWhenTheUserReadTheItemInTheAppBeforeItWasDue() {
        seedPhone();
        like(0, T0);
        awaitSent(1);
        like(1, T0.plusSeconds(5));
        var groupId = groupOfThePost();

        clock.set(T0.plusSeconds(20));
        markNotificationsReadUseCase.markRead(new MarkNotificationsReadCommand(new RecipientId(recipientId),
                NotificationIds.parse(List.of(groupId.toString())), null));
        dispatchAt(T0.plus(cooldown));

        assertThat(fakeSender.sent()).hasSize(1);
        assertThat(skipped()).singleElement()
                .satisfies(delivery -> assertThat(delivery.lastError()).isEqualTo("inbox item read in the app"));
    }

    @Test
    void shouldSkipTheTrailingPushWhenEveryLikeOfTheItemWasUndone() {
        seedPhone();
        like(0, T0);
        awaitSent(1);
        like(1, T0.plusSeconds(3));
        like(2, T0.plusSeconds(6));

        for (int i = 0; i < 3; i++) {
            removeNotificationsUseCase.remove(new RemoveNotificationsCommand(UUID.randomUUID(), UUID.randomUUID(),
                    new NotificationRemoval.ByActorOnPost(NotificationType.POST_LIKE, actors.get(i), postId)));
        }
        dispatchAt(T0.plus(cooldown));

        assertThat(seeder.groups()).isEmpty();
        assertThat(fakeSender.sent()).hasSize(1);
        assertThat(skipped()).singleElement()
                .satisfies(delivery -> assertThat(delivery.lastError()).isEqualTo("inbox item deleted"));
    }

    @Test
    void shouldPushEveryCollabRequestAtOnceAndNeverCoalesceTwoRequesters() {
        seedPhone();
        var collabId = UUID.randomUUID();
        seeder.seedCollab(collabId, recipientId, "Night walks");

        create(NotificationType.COLLAB_REQUEST, actors.get(0), NotificationTarget.collab(collabId), T0);
        awaitSent(1);
        clock.set(T0.plusSeconds(1));
        create(NotificationType.COLLAB_REQUEST, actors.get(1), NotificationTarget.collab(collabId),
                T0.plusSeconds(1));
        awaitSent(2);

        assertThat(fakeSender.messages()).extracting(PushMessage::body)
                .containsExactly("alice wants to join Night walks", "bob wants to join Night walks");
        assertThat(fakeSender.messages()).extracting(PushMessage::collapseKey).doesNotHaveDuplicates();
        assertThat(seeder.groups()).hasSize(2);
        assertThat(pending()).isEmpty();
    }

    @Test
    void shouldCarryTheLatestCommentAndItsPreviewInTheTrailingPushOfACommentBurst() {
        seedPhone();
        var comments = List.of(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
        var previews = List.of("First!", "So good", "Where is this?");
        for (int i = 0; i < 3; i++) {
            seeder.seedComment(comments.get(i), postId, actors.get(i), null, previews.get(i));
        }

        for (int i = 0; i < 3; i++) {
            var at = T0.plusSeconds(4L * i);
            clock.set(at);
            create(NotificationType.POST_COMMENT, actors.get(i), NotificationTarget.comment(postId, comments.get(i)),
                    at);
            if (i == 0) {
                awaitSent(1);
            }
        }
        dispatchAt(T0.plus(cooldown));

        assertThat(fakeSender.messages()).hasSize(2);
        assertThat(fakeSender.messages().get(0).body()).isEqualTo("alice commented: First!");
        var trailing = fakeSender.messages().get(1);
        assertThat(trailing.title()).isEqualTo("New comments");
        assertThat(trailing.body()).isEqualTo("carol and 2 others commented: Where is this?");
        assertThat(trailing.data()).containsEntry("commentId", comments.get(2).toString())
                .containsEntry("postId", postId.toString())
                .containsEntry("category", "comments");
    }

    @Test
    void shouldRetryTheCoalescedDeliveryWithTheTask69BackOffAndKeepItWhileMoreActivityArrives() {
        seedPhone();
        like(0, T0);
        awaitSent(1);
        like(1, T0.plusSeconds(5));
        fakeSender.respondWith(PushSendResult.retryableFailure("provider unavailable"));

        dispatchAt(T0.plus(cooldown));

        var initialBackoff = pushProperties.getDispatcher().getInitialBackoff();
        var retryAt = T0.plus(cooldown).plus(initialBackoff);
        assertThat(pending()).singleElement().satisfies(delivery -> {
            assertThat(delivery.attempts()).isEqualTo(1);
            assertThat(delivery.nextAttemptAt()).isEqualTo(retryAt);
            assertThat(delivery.lastError()).isEqualTo("provider unavailable");
        });

        like(2, T0.plus(cooldown).plusSeconds(10));
        assertThat(pending()).singleElement().satisfies(delivery -> {
            assertThat(delivery.nextAttemptAt()).as("the back-off owns a retry").isEqualTo(retryAt);
        });
        fakeSender.respondWith(PushSendResult.sent());
        dispatchAt(retryAt.minusSeconds(1));
        dispatchAt(retryAt);

        assertThat(fakeSender.messages()).hasSize(3);
        assertThat(fakeSender.messages().getLast().body()).isEqualTo("carol and 2 others liked your post");
        assertThat(seeder.pushDeliveries()).extracting(StoredPushDelivery::status, StoredPushDelivery::attempts)
                .containsExactlyInAnyOrder(
                        tuple(PushDeliveryStatus.SENT, 1),
                        tuple(PushDeliveryStatus.SENT, 2));
    }

    @Test
    void shouldKeepOnePendingDeliveryPerDeviceWhenConcurrentConsumersAddActivityToTheSameItem() throws Exception {
        var phone = seedPhone();
        var tablet = seeder.seedDevice(recipientId, DeviceTokenMother.token(), DevicePlatform.ANDROID, true);
        like(0, T0);
        awaitSent(2);
        var at = T0.plusSeconds(5);
        clock.set(at);
        var likers = new ArrayList<UUID>();
        for (int i = 0; i < 8; i++) {
            likers.add(UUID.randomUUID());
        }
        var barrier = new CyclicBarrier(likers.size());

        var results = new ArrayList<Future<Boolean>>();
        try (var executor = Executors.newFixedThreadPool(likers.size())) {
            for (var liker : likers) {
                results.add(executor.submit(() -> {
                    barrier.await();
                    return create(NotificationType.POST_LIKE, liker, NotificationTarget.post(postId), at);
                }));
            }
            for (var result : results) {
                assertThat(result.get()).isTrue();
            }
        }

        assertThat(seeder.groups()).singleElement()
                .satisfies(group -> assertThat(group.actorCount()).isEqualTo(9));
        assertThat(pending()).extracting(StoredPushDelivery::deviceId).containsExactlyInAnyOrder(phone, tablet);
        assertThat(pending()).allSatisfy(delivery -> {
            assertThat(delivery.firstPendingAt()).isEqualTo(at);
            assertThat(delivery.nextAttemptAt()).isEqualTo(T0.plus(cooldown));
        });
        assertThat(seeder.pushDeliveries()).hasSize(4);
    }

    private UUID seedPhone() {
        return seeder.seedDevice(recipientId, DeviceTokenMother.token(), DevicePlatform.IOS, true);
    }

    private void like(int actor, Instant at) {
        clock.set(at);
        create(NotificationType.POST_LIKE, actors.get(actor), NotificationTarget.post(postId), at);
    }

    private boolean create(NotificationType type, UUID actorId, NotificationTarget target, Instant occurredAt) {
        return createNotificationUseCase.create(new CreateNotificationCommand(UUID.randomUUID(), UUID.randomUUID(),
                occurredAt, type, recipientId, actorId, target));
    }

    /**
     * The scheduled dispatcher at {@code at}. A delivery the immediate dispatcher claimed concurrently is
     * waited for, so every delivery due at {@code at} is finished before the clock moves on.
     */
    private void dispatchAt(Instant at) {
        clock.set(at);
        pushDeliveryDispatcher.dispatch();
        await().atMost(TIMEOUT).until(() -> unfinishedDueAt(at) == 0);
    }

    private int unfinishedDueAt(Instant at) {
        return jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM push_deliveries
                 WHERE status = 'PROCESSING' OR (status = 'PENDING' AND next_attempt_at <= ?)
                """, Integer.class, Timestamp.from(at));
    }

    private void awaitSent(int count) {
        await().atMost(TIMEOUT).until(() -> fakeSender.sent().size() == count
                && seeder.pushDeliveries().stream().noneMatch(delivery ->
                        delivery.status() == PushDeliveryStatus.PROCESSING
                                || delivery.status() == PushDeliveryStatus.PENDING
                                && !delivery.nextAttemptAt().isAfter(clock.instant())));
    }

    private UUID groupOfThePost() {
        return seeder.groups().getFirst().id();
    }

    private List<StoredPushDelivery> pending() {
        return seeder.pushDeliveries().stream()
                .filter(delivery -> delivery.status() == PushDeliveryStatus.PENDING).toList();
    }

    private List<StoredPushDelivery> skipped() {
        return seeder.pushDeliveries().stream()
                .filter(delivery -> delivery.status() == PushDeliveryStatus.SKIPPED).toList();
    }

    private static Instant max(Instant first, Instant second) {
        return first.isAfter(second) ? first : second;
    }
}
