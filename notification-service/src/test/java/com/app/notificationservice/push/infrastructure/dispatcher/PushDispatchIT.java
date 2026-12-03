package com.app.notificationservice.push.infrastructure.dispatcher;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

import com.app.notificationservice.TestcontainersConfiguration;
import com.app.notificationservice.device.domain.enums.DevicePlatform;
import com.app.notificationservice.device.testutil.DeviceTokenMother;
import com.app.notificationservice.notification.application.commands.CreateNotificationCommand;
import com.app.notificationservice.notification.application.usecase.CreateNotificationUseCase;
import com.app.notificationservice.notification.domain.enums.NotificationType;
import com.app.notificationservice.notification.domain.model.valueobj.NotificationTarget;
import com.app.notificationservice.notification.testutil.PostEventMother;
import com.app.notificationservice.push.application.port.PushSendResult;
import com.app.notificationservice.push.application.usecase.DispatchPushDeliveriesUseCase;
import com.app.notificationservice.push.domain.enums.PushDeliveryStatus;
import com.app.notificationservice.push.infrastructure.config.PushProperties;
import com.app.notificationservice.push.testutil.FakePushNotificationSender;
import com.app.notificationservice.push.testutil.PushTestConfiguration;
import com.app.notificationservice.shared.infrastructure.mapper.JsonMapper;
import com.app.notificationservice.shared.infrastructure.rabbitmq.config.RabbitMQProperties;
import com.app.notificationservice.shared.testutil.ControllableClock;
import com.app.notificationservice.shared.testutil.NotificationIntegrationSeeder;
import com.app.notificationservice.shared.testutil.StoredPushDelivery;
import com.app.notificationservice.shared.testutil.TestEventPublisher;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;
import static org.assertj.core.api.Assertions.tuple;
import static org.awaitility.Awaitility.await;

/** The whole pipeline with the fake sender: enqueue, immediate and scheduled dispatch. */
@ActiveProfiles("test")
@Import({TestcontainersConfiguration.class, PushTestConfiguration.class})
@SpringBootTest
class PushDispatchIT {

    private static final Duration TIMEOUT = Duration.ofSeconds(20);
    private static final String TASK_EXECUTOR_THREAD_PREFIX = "task-";

    private static final UUID RECIPIENT_ID = UUID.randomUUID();
    private static final UUID ACTOR_ID = UUID.randomUUID();
    private static final UUID POST_ID = UUID.randomUUID();

    @Autowired
    private FakePushNotificationSender fakeSender;
    @Autowired
    private CreateNotificationUseCase createNotificationUseCase;
    @Autowired
    private PushDeliveryDispatcher pushDeliveryDispatcher;
    @Autowired
    private DispatchPushDeliveriesUseCase dispatchPushDeliveriesUseCase;
    @Autowired
    private PushProperties pushProperties;
    @Autowired
    private TransactionTemplate transactionTemplate;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private RabbitTemplate rabbitTemplate;
    @Autowired
    private JsonMapper jsonMapper;
    @Autowired
    private RabbitMQProperties rabbitMQProperties;
    @Autowired
    private ControllableClock clock;

    private NotificationIntegrationSeeder seeder;

    @BeforeEach
    void setUp() {
        seeder = new NotificationIntegrationSeeder(jdbcTemplate);
        seeder.reset();
        fakeSender.reset();
        clock.reset();
        seeder.seedUser(ACTOR_ID, "alice", "ACCEPTED");
    }

    @Test
    void shouldEnqueueInTheNotificationTransactionAndPushToEveryActiveDeviceAfterCommit() {
        var phone = DeviceTokenMother.token();
        var tablet = DeviceTokenMother.token();
        seeder.seedDevice(RECIPIENT_ID, phone, DevicePlatform.IOS, true);
        seeder.seedDevice(RECIPIENT_ID, tablet, DevicePlatform.ANDROID, true);
        seeder.seedDevice(RECIPIENT_ID, DeviceTokenMother.token(), DevicePlatform.ANDROID, false);
        seeder.seedDevice(ACTOR_ID, DeviceTokenMother.token(), DevicePlatform.IOS, true);
        seeder.seedNotification(NotificationType.FOLLOW, RECIPIENT_ID, UUID.randomUUID(), NotificationTarget.none(),
                false);

        var inTransaction = transactionTemplate.execute(status -> {
            createNotificationUseCase.create(postLike());
            return new int[] {
                    countPendingDeliveries(),
                    CompletableFuture.supplyAsync(this::countPendingDeliveries).join(),
                    fakeSender.sent().size()
            };
        });

        assertThat(inTransaction).as("pending in the transaction, visible outside it, sent before commit")
                .containsExactly(2, 0, 0);
        await().atMost(TIMEOUT).untilAsserted(() -> assertThat(seeder.pushDeliveries())
                .hasSize(2)
                .allSatisfy(delivery -> {
                    assertThat(delivery.status()).isEqualTo(PushDeliveryStatus.SENT);
                    assertThat(delivery.attempts()).isEqualTo(1);
                    assertThat(delivery.sentAt()).isNotNull();
                }));
        assertThat(fakeSender.messages()).extracting(message -> message.token().value())
                .containsExactlyInAnyOrder(phone, tablet);
        var group = seeder.groupOf(seeder.notifications().stream()
                .filter(notification -> notification.type() == NotificationType.POST_LIKE).findFirst().orElseThrow()
                .id());
        assertThat(seeder.pushDeliveries())
                .allSatisfy(delivery -> assertThat(delivery.groupId()).isEqualTo(group.id()));
        assertThat(fakeSender.messages()).allSatisfy(message -> {
            assertThat(message.title()).isEqualTo("New like");
            assertThat(message.body()).isEqualTo("alice liked your post");
            assertThat(message.badge()).isEqualTo(2);
            assertThat(message.collapseKey()).isEqualTo("group:" + group.id());
            assertThat(message.timeToLive()).isEqualTo(pushProperties.getTtl());
            assertThat(message.data()).containsOnly(
                    entry("notificationId", group.id().toString()),
                    entry("type", NotificationType.POST_LIKE.name()),
                    entry("category", "likes"),
                    entry("actorId", ACTOR_ID.toString()),
                    entry("actorCount", "1"),
                    entry("postId", POST_ID.toString()),
                    entry("lastActivityAt", group.lastActivityAt().toString()));
        });
        assertThat(seeder.groupOf(group.latestNotificationId()).lastPushedAt()).isNotNull();
        assertPortNeverCalledInATransaction();
        assertSentFromTheApplicationTaskExecutor();
    }

    @Test
    void shouldNeitherEnqueueNorPushWhenTheNotificationTransactionRollsBack() {
        seeder.seedDevice(RECIPIENT_ID, DeviceTokenMother.token(), DevicePlatform.IOS, true);

        transactionTemplate.executeWithoutResult(status -> {
            createNotificationUseCase.create(postLike());
            status.setRollbackOnly();
        });
        pushDeliveryDispatcher.dispatch();

        assertThat(seeder.notifications()).isEmpty();
        assertThat(seeder.pushDeliveries()).isEmpty();
        assertThat(fakeSender.sent()).isEmpty();
    }

    @Test
    void shouldCreateTheNotificationWithoutDeliveriesWhenTheRecipientHasNoActiveDevice() {
        seeder.seedDevice(RECIPIENT_ID, DeviceTokenMother.token(), DevicePlatform.IOS, false);

        var created = createNotificationUseCase.create(postLike());
        pushDeliveryDispatcher.dispatch();

        assertThat(created).isTrue();
        assertThat(seeder.notifications()).hasSize(1);
        assertThat(seeder.pushDeliveries()).isEmpty();
        assertThat(fakeSender.sent()).isEmpty();
    }

    @Test
    void shouldRetryARetryableFailureWithBackOffAndFailItAfterMaxAttempts() {
        var token = DeviceTokenMother.token();
        seeder.seedDevice(RECIPIENT_ID, token, DevicePlatform.ANDROID, true);
        fakeSender.respondWith(PushSendResult.retryableFailure("provider unavailable"));
        var beforeFirstAttempt = Instant.now();

        createNotificationUseCase.create(postLike());

        var retried = await().atMost(TIMEOUT).until(this::onlyDelivery,
                delivery -> delivery.status() == PushDeliveryStatus.PENDING && delivery.attempts() == 1);
        assertThat(retried.nextAttemptAt())
                .isAfter(beforeFirstAttempt.plus(pushProperties.getDispatcher().getInitialBackoff())
                        .minusSeconds(1));
        assertThat(retried.lastError()).isEqualTo("provider unavailable");

        pushDeliveryDispatcher.dispatch();
        assertThat(onlyDelivery().attempts()).as("not due yet").isEqualTo(1);

        var maxAttempts = pushProperties.getDispatcher().getMaxAttempts();
        for (int attempt = 2; attempt <= maxAttempts; attempt++) {
            makeDue(retried.id());
            pushDeliveryDispatcher.dispatch();
            assertThat(onlyDelivery().attempts()).isEqualTo(attempt);
        }

        var failed = onlyDelivery();
        assertThat(failed.status()).isEqualTo(PushDeliveryStatus.FAILED);
        assertThat(failed.attempts()).isEqualTo(maxAttempts);
        assertThat(fakeSender.sent()).hasSize(maxAttempts);
        assertPortNeverCalledInATransaction();
    }

    @Test
    void shouldFailTheDeliveryAndDeactivateTheDeviceOnAnInvalidTokenThenStopPushingToIt() {
        var rejected = DeviceTokenMother.token();
        var valid = DeviceTokenMother.token();
        var rejectedDevice = seeder.seedDevice(RECIPIENT_ID, rejected, DevicePlatform.IOS, true);
        seeder.seedDevice(RECIPIENT_ID, valid, DevicePlatform.ANDROID, true);
        fakeSender.respondWith(rejected, PushSendResult.invalidToken("unregistered"));

        createNotificationUseCase.create(postLike());

        await().atMost(TIMEOUT).untilAsserted(() -> assertThat(seeder.pushDeliveries())
                .extracting(StoredPushDelivery::deviceId, StoredPushDelivery::status)
                .containsExactlyInAnyOrder(
                        tuple(rejectedDevice, PushDeliveryStatus.FAILED),
                        tuple(deviceIdOf(valid), PushDeliveryStatus.SENT)));
        assertThat(seeder.row("user_devices", "id", rejectedDevice))
                .containsEntry("active", false)
                .extractingByKey("deactivated_at").isNotNull();

        fakeSender.reset();
        createNotificationUseCase.create(follow());

        await().atMost(TIMEOUT).until(() -> fakeSender.sent().size() == 1);
        assertThat(fakeSender.messages()).extracting(message -> message.token().value()).containsExactly(valid);
        assertThat(seeder.pushDeliveries()).hasSize(3);
    }

    @Test
    void shouldSkipADeliveryWhoseInboxItemWasDeletedBeforeDispatchWithoutPushing() {
        var deviceId = seeder.seedDevice(RECIPIENT_ID, DeviceTokenMother.token(), DevicePlatform.IOS, true);
        var groupId = seeder.groupIdOf(seeder.seedNotification(NotificationType.POST_LIKE, RECIPIENT_ID, ACTOR_ID,
                NotificationTarget.post(POST_ID), false));
        var deliveryId = seeder.seedPendingPushDelivery(groupId, deviceId);
        jdbcTemplate.update("DELETE FROM notifications WHERE group_id = ?", groupId);
        jdbcTemplate.update("DELETE FROM notification_groups WHERE id = ?", groupId);

        pushDeliveryDispatcher.dispatch();

        assertThat(seeder.pushDelivery(deliveryId).status()).isEqualTo(PushDeliveryStatus.SKIPPED);
        assertThat(seeder.pushDelivery(deliveryId).lastError()).isEqualTo("inbox item deleted");
        assertThat(fakeSender.sent()).isEmpty();
    }

    @Test
    void shouldSendDeliveriesLeftPendingByAStoppedProcessAndReclaimExpiredLeases() {
        var pendingToken = DeviceTokenMother.token();
        var leasedToken = DeviceTokenMother.token();
        var groupId = seeder.groupIdOf(seeder.seedNotification(NotificationType.POST_LIKE, RECIPIENT_ID, ACTOR_ID,
                NotificationTarget.post(POST_ID), false));
        var pending = seeder.seedPendingPushDelivery(groupId,
                seeder.seedDevice(RECIPIENT_ID, pendingToken, DevicePlatform.IOS, true));
        var expiredLease = Instant.now().minus(pushProperties.getDispatcher().getLockTimeout()).minusSeconds(30);
        var leased = seeder.seedPushDelivery(groupId,
                seeder.seedDevice(RECIPIENT_ID, leasedToken, DevicePlatform.ANDROID, true),
                PushDeliveryStatus.PROCESSING, 1, expiredLease, Instant.now().minusSeconds(120),
                Instant.now().minusSeconds(120));

        pushDeliveryDispatcher.dispatch();

        assertThat(seeder.pushDelivery(pending)).satisfies(delivery -> {
            assertThat(delivery.status()).isEqualTo(PushDeliveryStatus.SENT);
            assertThat(delivery.attempts()).isEqualTo(1);
        });
        assertThat(seeder.pushDelivery(leased)).satisfies(delivery -> {
            assertThat(delivery.status()).isEqualTo(PushDeliveryStatus.SENT);
            assertThat(delivery.attempts()).isEqualTo(2);
        });
        assertThat(fakeSender.messages()).extracting(message -> message.token().value())
                .containsExactlyInAnyOrder(pendingToken, leasedToken);
        assertPortNeverCalledInATransaction();
    }

    @Test
    void shouldSendEachDeliveryOnceWithTwoConcurrentDispatchers() throws Exception {
        var groupId = seeder.groupIdOf(seeder.seedNotification(NotificationType.POST_LIKE, RECIPIENT_ID, ACTOR_ID,
                NotificationTarget.post(POST_ID), false));
        var tokens = new ArrayList<String>();
        for (int i = 0; i < 40; i++) {
            var token = DeviceTokenMother.token();
            tokens.add(token);
            seeder.seedPendingPushDelivery(groupId,
                    seeder.seedDevice(RECIPIENT_ID, token, DevicePlatform.IOS, true));
        }
        var barrier = new CyclicBarrier(2);

        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> {
                barrier.await();
                return dispatchPushDeliveriesUseCase.dispatchDue();
            });
            var second = executor.submit(() -> {
                barrier.await();
                return dispatchPushDeliveriesUseCase.dispatchDue();
            });
            assertThat(first.get() + second.get()).isEqualTo(tokens.size());
        }

        assertThat(fakeSender.messages()).extracting(message -> message.token().value())
                .doesNotHaveDuplicates()
                .containsExactlyInAnyOrderElementsOf(tokens);
        assertThat(seeder.pushDeliveries()).allSatisfy(delivery -> {
            assertThat(delivery.status()).isEqualTo(PushDeliveryStatus.SENT);
            assertThat(delivery.attempts()).isEqualTo(1);
        });
    }

    @Test
    void shouldPushALikeConsumedFromRabbitMQOnceItsNotificationCommitted() {
        var token = DeviceTokenMother.token();
        seeder.seedPost(POST_ID, RECIPIENT_ID);
        seeder.seedDevice(RECIPIENT_ID, token, DevicePlatform.IOS, true);
        var like = PostEventMother.likeCreated(POST_ID, ACTOR_ID);

        new TestEventPublisher(rabbitTemplate, jsonMapper).publish(
                rabbitMQProperties.getExchange().getPost().getEvents(),
                rabbitMQProperties.getRk().getPost().getLike().getCreated(), like);

        await().atMost(TIMEOUT).untilAsserted(() -> assertThat(seeder.pushDeliveries())
                .singleElement()
                .satisfies(delivery -> assertThat(delivery.status()).isEqualTo(PushDeliveryStatus.SENT)));
        var notification = seeder.notifications().getFirst();
        assertThat(notification.sourceEventId()).isEqualTo(like.id());
        assertThat(fakeSender.messages()).singleElement().satisfies(message -> {
            assertThat(message.token().value()).isEqualTo(token);
            assertThat(message.body()).isEqualTo("alice liked your post");
            assertThat(message.badge()).isEqualTo(1);
            assertThat(message.data()).containsEntry("notificationId", notification.groupId().toString())
                    .containsEntry("type", NotificationType.POST_LIKE.name())
                    .containsEntry("postId", POST_ID.toString());
        });
        assertPortNeverCalledInATransaction();
        assertSentFromTheApplicationTaskExecutor();
    }

    private void assertPortNeverCalledInATransaction() {
        assertThat(fakeSender.sent()).isNotEmpty().allSatisfy(sent ->
                assertThat(sent.transactionActive()).as("transaction open while calling the port").isFalse());
    }

    /** The immediate path hands the work to the application task executor, never the listener/caller thread. */
    private void assertSentFromTheApplicationTaskExecutor() {
        assertThat(fakeSender.sent()).isNotEmpty().allSatisfy(sent ->
                assertThat(sent.threadName()).startsWith(TASK_EXECUTOR_THREAD_PREFIX));
    }

    private CreateNotificationCommand postLike() {
        return new CreateNotificationCommand(UUID.randomUUID(), UUID.randomUUID(), Instant.now(),
                NotificationType.POST_LIKE, RECIPIENT_ID, ACTOR_ID, NotificationTarget.post(POST_ID));
    }

    private CreateNotificationCommand follow() {
        return new CreateNotificationCommand(UUID.randomUUID(), UUID.randomUUID(), Instant.now(),
                NotificationType.FOLLOW, RECIPIENT_ID, ACTOR_ID, NotificationTarget.none());
    }

    private int countPendingDeliveries() {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM push_deliveries WHERE status = ?", Integer.class,
                PushDeliveryStatus.PENDING.name());
    }

    private StoredPushDelivery onlyDelivery() {
        List<StoredPushDelivery> deliveries = seeder.pushDeliveries();
        assertThat(deliveries).hasSize(1);
        return deliveries.getFirst();
    }

    private void makeDue(UUID deliveryId) {
        jdbcTemplate.update("UPDATE push_deliveries SET next_attempt_at = ? WHERE id = ?",
                Timestamp.from(Instant.now().minusSeconds(1)), deliveryId);
    }

    private UUID deviceIdOf(String token) {
        return jdbcTemplate.queryForObject("SELECT id FROM user_devices WHERE token = ?", UUID.class, token);
    }
}
