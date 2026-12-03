package com.app.notificationservice.push.infrastructure.repository;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;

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
import com.app.notificationservice.device.domain.enums.DevicePlatform;
import com.app.notificationservice.device.testutil.DeviceTokenMother;
import com.app.notificationservice.notification.domain.enums.NotificationType;
import com.app.notificationservice.notification.domain.model.valueobj.NotificationTarget;
import com.app.notificationservice.push.application.repository.PushDeliveryRepository;
import com.app.notificationservice.push.domain.enums.PushDeliveryStatus;
import com.app.notificationservice.push.domain.model.PushDelivery;
import com.app.notificationservice.shared.testutil.NotificationIntegrationSeeder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class PushDeliveryRepositoryIT {

    private static final Duration LOCK_TIMEOUT = Duration.ofSeconds(60);

    private static final UUID RECIPIENT_ID = UUID.randomUUID();
    private static final UUID ACTOR_ID = UUID.randomUUID();
    private static final UUID OTHER_USER_ID = UUID.randomUUID();

    @Autowired
    private PushDeliveryRepository pushDeliveryRepository;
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
    void shouldEnqueueOnePendingDeliveryPerActiveDeviceOfTheRecipientExactlyOnce() {
        var notificationId = seedFollow();
        var phone = seeder.seedDevice(RECIPIENT_ID, DeviceTokenMother.token(), DevicePlatform.IOS, true);
        var tablet = seeder.seedDevice(RECIPIENT_ID, DeviceTokenMother.token(), DevicePlatform.ANDROID, true);
        seeder.seedDevice(RECIPIENT_ID, DeviceTokenMother.token(), DevicePlatform.ANDROID, false);
        seeder.seedDevice(OTHER_USER_ID, DeviceTokenMother.token(), DevicePlatform.IOS, true);

        var first = transactionTemplate.execute(
                status -> pushDeliveryRepository.enqueueForActiveDevices(notificationId));
        var again = transactionTemplate.execute(
                status -> pushDeliveryRepository.enqueueForActiveDevices(notificationId));

        assertThat(first).isEqualTo(2);
        assertThat(again).isZero();
        assertThat(seeder.pushDeliveries())
                .allSatisfy(delivery -> {
                    assertThat(delivery.notificationId()).isEqualTo(notificationId);
                    assertThat(delivery.status()).isEqualTo(PushDeliveryStatus.PENDING);
                    assertThat(delivery.attempts()).isZero();
                    assertThat(delivery.lockedAt()).isNull();
                    assertThat(delivery.nextAttemptAt()).isNotNull();
                })
                .extracting(delivery -> delivery.deviceId())
                .containsExactlyInAnyOrder(phone, tablet);
    }

    @Test
    void shouldRefuseToEnqueueOutsideTheNotificationTransaction() {
        var notificationId = seedFollow();

        assertThatThrownBy(() -> pushDeliveryRepository.enqueueForActiveDevices(notificationId))
                .isInstanceOf(IllegalTransactionStateException.class);
    }

    @Test
    void shouldClaimOnlyDueDeliveriesAndCountTheAttempt() {
        var notificationId = seedFollow();
        var device = seedDevice();
        var due = seeder.seedPendingPushDelivery(notificationId, device);
        var later = seeder.seedPushDelivery(notificationId, seedDevice(), PushDeliveryStatus.PENDING, 1, null,
                Instant.now().plusSeconds(600), Instant.now());
        seeder.seedPushDelivery(notificationId, seedDevice(), PushDeliveryStatus.SENT, 1, null,
                Instant.now().minusSeconds(60), Instant.now().minusSeconds(60));

        var claimed = pushDeliveryRepository.claimNextDue(lockedBefore());
        var nothingElse = pushDeliveryRepository.claimNextDue(lockedBefore());

        assertThat(claimed).hasValueSatisfying(delivery -> {
            assertThat(delivery.id()).isEqualTo(due);
            assertThat(delivery.notificationId()).isEqualTo(notificationId);
            assertThat(delivery.deviceId()).isEqualTo(device);
            assertThat(delivery.attempts()).isEqualTo(1);
        });
        assertThat(nothingElse).isEmpty();
        assertThat(seeder.pushDelivery(due).status()).isEqualTo(PushDeliveryStatus.PROCESSING);
        assertThat(seeder.pushDelivery(due).lockedAt()).isNotNull();
        assertThat(seeder.pushDelivery(later).status()).isEqualTo(PushDeliveryStatus.PENDING);
    }

    @Test
    void shouldReclaimAProcessingDeliveryWhoseLeaseExpiredButNotAFreshOne() {
        var notificationId = seedFollow();
        var expired = seeder.seedPushDelivery(notificationId, seedDevice(), PushDeliveryStatus.PROCESSING, 1,
                Instant.now().minus(LOCK_TIMEOUT.multipliedBy(5)), Instant.now().minusSeconds(600),
                Instant.now().minusSeconds(600));
        var fresh = seeder.seedPushDelivery(notificationId, seedDevice(), PushDeliveryStatus.PROCESSING, 1,
                Instant.now(), Instant.now().minusSeconds(600), Instant.now().minusSeconds(600));

        var claimed = pushDeliveryRepository.claimNextDue(lockedBefore());

        assertThat(claimed).hasValueSatisfying(delivery -> {
            assertThat(delivery.id()).isEqualTo(expired);
            assertThat(delivery.attempts()).isEqualTo(2);
        });
        assertThat(pushDeliveryRepository.claimNextDue(lockedBefore())).isEmpty();
        assertThat(seeder.pushDelivery(fresh).attempts()).isEqualTo(1);
    }

    @Test
    void shouldSkipADeliveryLockedByAnotherDispatcherInsteadOfWaiting() {
        var notificationId = seedFollow();
        var locked = seeder.seedPushDelivery(notificationId, seedDevice(), PushDeliveryStatus.PENDING, 0, null,
                Instant.now().minusSeconds(120), Instant.now().minusSeconds(120));
        var free = seeder.seedPushDelivery(notificationId, seedDevice(), PushDeliveryStatus.PENDING, 0, null,
                Instant.now().minusSeconds(60), Instant.now().minusSeconds(60));

        var claimed = transactionTemplate.execute(status -> {
            jdbcTemplate.queryForObject("SELECT id FROM push_deliveries WHERE id = ? FOR UPDATE", UUID.class, locked);
            return pushDeliveryRepository.claimNextDue(lockedBefore());
        });

        assertThat(claimed).hasValueSatisfying(delivery -> assertThat(delivery.id()).isEqualTo(free));
        assertThat(seeder.pushDelivery(locked).status()).isEqualTo(PushDeliveryStatus.PENDING);
    }

    @Test
    void shouldNeverHandTheSameDeliveryToTwoConcurrentClaimers() throws Exception {
        var notificationId = seedFollow();
        var seeded = new HashSet<UUID>();
        for (int i = 0; i < 30; i++) {
            seeded.add(seeder.seedPendingPushDelivery(notificationId, seedDevice()));
        }
        var barrier = new CyclicBarrier(2);
        Callable<List<UUID>> claimer = () -> {
            barrier.await();
            var claimed = new ArrayList<UUID>();
            var next = pushDeliveryRepository.claimNextDue(lockedBefore());
            while (next.isPresent()) {
                claimed.add(next.get().id());
                next = pushDeliveryRepository.claimNextDue(lockedBefore());
            }
            return claimed;
        };

        List<UUID> first;
        List<UUID> second;
        try (var executor = Executors.newFixedThreadPool(2)) {
            var firstFuture = executor.submit(claimer);
            var secondFuture = executor.submit(claimer);
            first = firstFuture.get();
            second = secondFuture.get();
        }

        var all = new ArrayList<>(first);
        all.addAll(second);
        assertThat(all).doesNotHaveDuplicates().containsExactlyInAnyOrderElementsOf(seeded);
    }

    @Test
    void shouldClaimOnlyThePendingDueDeliveriesOfTheGivenNotification() {
        var notificationId = seedFollow();
        var otherNotificationId = seeder.seedNotification(NotificationType.FOLLOW, OTHER_USER_ID, ACTOR_ID,
                NotificationTarget.none(), false);
        var own = seeder.seedPendingPushDelivery(notificationId, seedDevice());
        seeder.seedPendingPushDelivery(otherNotificationId, seedDevice());
        seeder.seedPushDelivery(notificationId, seedDevice(), PushDeliveryStatus.PENDING, 1, null,
                Instant.now().plusSeconds(600), Instant.now());

        var claimed = pushDeliveryRepository.claimNextPending(notificationId);

        assertThat(claimed).hasValueSatisfying(delivery -> assertThat(delivery.id()).isEqualTo(own));
        assertThat(pushDeliveryRepository.claimNextPending(notificationId)).isEmpty();
    }

    @Test
    void shouldReleaseAClaimOnlyFromItsCurrentOwner() {
        var notificationId = seedFollow();
        var deliveryId = seeder.seedPushDelivery(notificationId, seedDevice(), PushDeliveryStatus.PENDING, 0, null,
                Instant.now().minusSeconds(5), Instant.now().minusSeconds(5));
        var firstClaim = pushDeliveryRepository.claimNextDue(lockedBefore()).orElseThrow();
        jdbcTemplate.update("UPDATE push_deliveries SET locked_at = ? WHERE id = ?",
                Timestamp.from(Instant.now().minus(LOCK_TIMEOUT.multipliedBy(2))), deliveryId);
        var secondClaim = pushDeliveryRepository.claimNextDue(lockedBefore()).orElseThrow();
        var nextAttemptAt = NotificationIntegrationSeeder.now().plusSeconds(30);

        var staleReleased = pushDeliveryRepository.markFailed(firstClaim, "stale failure");
        var currentReleased = pushDeliveryRepository.markForRetry(secondClaim, nextAttemptAt, "throttled");

        assertThat(staleReleased).isFalse();
        assertThat(currentReleased).isTrue();
        var stored = seeder.pushDelivery(deliveryId);
        assertThat(stored.status()).isEqualTo(PushDeliveryStatus.PENDING);
        assertThat(stored.attempts()).isEqualTo(2);
        assertThat(stored.nextAttemptAt()).isEqualTo(nextAttemptAt);
        assertThat(stored.lastError()).isEqualTo("throttled");
        assertThat(stored.lockedAt()).isNull();
    }

    @Test
    void shouldCloseClaimsAsFailedOrSkipped() {
        var notificationId = seedFollow();
        var failed = claim(seeder.seedPendingPushDelivery(notificationId, seedDevice()));
        var skipped = claim(seeder.seedPendingPushDelivery(notificationId, seedDevice()));

        assertThat(pushDeliveryRepository.markFailed(failed, "payload rejected")).isTrue();
        assertThat(pushDeliveryRepository.markSkipped(skipped, "notification deleted")).isTrue();

        assertThat(seeder.pushDelivery(failed.id()))
                .satisfies(delivery -> {
                    assertThat(delivery.status()).isEqualTo(PushDeliveryStatus.FAILED);
                    assertThat(delivery.lastError()).isEqualTo("payload rejected");
                    assertThat(delivery.lockedAt()).isNull();
                });
        assertThat(seeder.pushDelivery(skipped.id()).status()).isEqualTo(PushDeliveryStatus.SKIPPED);
        assertThat(pushDeliveryRepository.markSkipped(skipped, "again")).isFalse();
    }

    @Test
    void shouldMarkADeliverySentWithItsSendTime() {
        var delivery = claim(seeder.seedPendingPushDelivery(seedFollow(), seedDevice()));

        pushDeliveryRepository.markSent(delivery.id());

        var stored = seeder.pushDelivery(delivery.id());
        assertThat(stored.status()).isEqualTo(PushDeliveryStatus.SENT);
        assertThat(stored.sentAt()).isNotNull();
        assertThat(stored.lockedAt()).isNull();
        assertThat(stored.lastError()).isNull();
    }

    @Test
    void shouldReadTheNotificationTheDisplayDataTheUnreadCountAndTheDevice() {
        var postId = UUID.randomUUID();
        var commentId = UUID.randomUUID();
        seeder.seedUser(ACTOR_ID, "alice", "ACCEPTED");
        var repliedCommentId = UUID.randomUUID();
        seeder.seedComment(commentId, postId, ACTOR_ID, repliedCommentId);
        var notificationId = seeder.seedNotification(NotificationType.COMMENT_REPLY, RECIPIENT_ID, ACTOR_ID,
                NotificationTarget.reply(postId, commentId, repliedCommentId), false);
        seeder.seedNotification(NotificationType.FOLLOW, RECIPIENT_ID, OTHER_USER_ID, NotificationTarget.none(), false);
        seeder.seedNotification(NotificationType.POST_LIKE, RECIPIENT_ID, OTHER_USER_ID,
                NotificationTarget.post(postId), true);
        var token = DeviceTokenMother.token();
        var deviceId = seeder.seedDevice(RECIPIENT_ID, token, DevicePlatform.ANDROID, true);
        var deliveryId = seeder.seedPendingPushDelivery(notificationId, deviceId);

        var view = pushDeliveryRepository.findView(deliveryId).orElseThrow();

        assertThat(view.deliveryId()).isEqualTo(deliveryId);
        assertThat(view.notificationId()).isEqualTo(notificationId);
        assertThat(view.type()).isEqualTo(NotificationType.COMMENT_REPLY);
        assertThat(view.recipientId()).isEqualTo(RECIPIENT_ID);
        assertThat(view.actorId()).isEqualTo(ACTOR_ID);
        assertThat(view.postId()).isEqualTo(postId);
        assertThat(view.commentId()).isEqualTo(commentId);
        assertThat(view.collabId()).isNull();
        assertThat(view.actorUsername()).isEqualTo("alice");
        assertThat(view.commentPreview()).isEqualTo("preview");
        assertThat(view.unreadCount()).isEqualTo(2);
        assertThat(view.deviceId()).isEqualTo(deviceId);
        assertThat(view.deviceUserId()).isEqualTo(RECIPIENT_ID);
        assertThat(view.token()).isEqualTo(token);
        assertThat(view.platform()).isEqualTo(DevicePlatform.ANDROID);
        assertThat(view.deviceActive()).isTrue();
    }

    @Test
    void shouldCountUnreadInboxItemsNotIndividualNotificationsForTheBadge() {
        var postId = UUID.randomUUID();
        var notificationId = seeder.seedNotification(NotificationType.POST_LIKE, RECIPIENT_ID, ACTOR_ID,
                NotificationTarget.post(postId), false);
        seeder.seedNotification(NotificationType.POST_LIKE, RECIPIENT_ID, OTHER_USER_ID,
                NotificationTarget.post(postId), false);
        seeder.seedNotification(NotificationType.POST_LIKE, RECIPIENT_ID, UUID.randomUUID(),
                NotificationTarget.post(postId), false);
        seeder.seedNotification(NotificationType.POST_SHARE, RECIPIENT_ID, ACTOR_ID,
                NotificationTarget.post(postId), true);
        var deliveryId = seeder.seedPendingPushDelivery(notificationId, seedDevice());

        var view = pushDeliveryRepository.findView(deliveryId).orElseThrow();

        assertThat(seeder.notifications()).hasSize(4);
        assertThat(view.unreadCount()).isEqualTo(1);
    }

    @Test
    void shouldReadTheCollabTitleOfACollabNotification() {
        var collabId = UUID.randomUUID();
        seeder.seedCollab(collabId, RECIPIENT_ID);
        var notificationId = seeder.seedNotification(NotificationType.COLLAB_REQUEST, RECIPIENT_ID, ACTOR_ID,
                NotificationTarget.collab(collabId), false);
        var deliveryId = seeder.seedPendingPushDelivery(notificationId, seedDevice());

        var view = pushDeliveryRepository.findView(deliveryId).orElseThrow();

        assertThat(view.collabTitle()).isEqualTo("title");
        assertThat(view.actorUsername()).isNull();
    }

    @Test
    void shouldReadEmptyNotificationAndDeviceColumnsOnceTheyAreDeleted() {
        var notificationId = seedFollow();
        var deviceId = seedDevice();
        var deliveryId = seeder.seedPendingPushDelivery(notificationId, deviceId);
        jdbcTemplate.update("DELETE FROM notifications WHERE id = ?", notificationId);
        jdbcTemplate.update("DELETE FROM user_devices WHERE id = ?", deviceId);

        var view = pushDeliveryRepository.findView(deliveryId).orElseThrow();

        assertThat(view.notificationExists()).isFalse();
        assertThat(view.deviceExists()).isFalse();
        assertThat(view.deviceActive()).isFalse();
        assertThat(view.unreadCount()).isZero();
    }

    @Test
    void shouldDeleteOnlyFinishedDeliveriesCreatedBeforeTheCutoffUpToTheLimit() {
        var notificationId = seedFollow();
        var old = Instant.now().minus(Duration.ofDays(10));
        var oldSent = seedFinished(notificationId, PushDeliveryStatus.SENT, old);
        var oldFailed = seedFinished(notificationId, PushDeliveryStatus.FAILED, old);
        var oldSkipped = seedFinished(notificationId, PushDeliveryStatus.SKIPPED, old);
        seedFinished(notificationId, PushDeliveryStatus.PENDING, old);
        seedFinished(notificationId, PushDeliveryStatus.PROCESSING, old);
        seedFinished(notificationId, PushDeliveryStatus.SENT, Instant.now());
        var cutoff = Instant.now().minus(Duration.ofDays(7));

        var firstBatch = pushDeliveryRepository.deleteFinishedBefore(cutoff, 2);
        var secondBatch = pushDeliveryRepository.deleteFinishedBefore(cutoff, 2);

        assertThat(firstBatch).isEqualTo(2);
        assertThat(secondBatch).isEqualTo(1);
        assertThat(seeder.pushDeliveries()).extracting(delivery -> delivery.id())
                .doesNotContain(oldSent, oldFailed, oldSkipped)
                .hasSize(3);
    }

    private UUID seedFinished(UUID notificationId, PushDeliveryStatus status, Instant createdAt) {
        return seeder.seedPushDelivery(notificationId, seedDevice(), status, 1, null, createdAt, createdAt);
    }

    private PushDelivery claim(UUID deliveryId) {
        var claimed = pushDeliveryRepository.claimNextDue(lockedBefore()).orElseThrow();
        assertThat(claimed.id()).isEqualTo(deliveryId);
        return claimed;
    }

    private UUID seedFollow() {
        return seeder.seedNotification(NotificationType.FOLLOW, RECIPIENT_ID, ACTOR_ID, NotificationTarget.none(),
                false);
    }

    private UUID seedDevice() {
        return seeder.seedDevice(RECIPIENT_ID, DeviceTokenMother.token(), DevicePlatform.IOS, true);
    }

    private static Instant lockedBefore() {
        return Instant.now().minus(LOCK_TIMEOUT);
    }
}
