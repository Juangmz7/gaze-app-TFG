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
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;

import com.app.notificationservice.TestcontainersConfiguration;
import com.app.notificationservice.device.domain.enums.DevicePlatform;
import com.app.notificationservice.device.testutil.DeviceTokenMother;
import com.app.notificationservice.notification.domain.enums.NotificationType;
import com.app.notificationservice.notification.domain.model.valueobj.NotificationTarget;
import com.app.notificationservice.push.application.dto.PushGroupStatus;
import com.app.notificationservice.push.application.repository.PushDeliveryRepository;
import com.app.notificationservice.push.domain.enums.PushDeliveryStatus;
import com.app.notificationservice.push.domain.model.PushDelivery;
import com.app.notificationservice.push.domain.model.PushSchedule;
import com.app.notificationservice.shared.testutil.NotificationIntegrationSeeder;
import com.app.notificationservice.shared.testutil.StoredPushDelivery;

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
    private Instant now;

    @BeforeEach
    void setUp() {
        seeder = new NotificationIntegrationSeeder(jdbcTemplate);
        seeder.reset();
        now = NotificationIntegrationSeeder.now();
    }

    @Test
    void shouldScheduleOnePendingDeliveryPerActiveDeviceOfTheRecipient() {
        var groupId = seedFollowGroup();
        var phone = seeder.seedDevice(RECIPIENT_ID, DeviceTokenMother.token(), DevicePlatform.IOS, true);
        var tablet = seeder.seedDevice(RECIPIENT_ID, DeviceTokenMother.token(), DevicePlatform.ANDROID, true);
        seeder.seedDevice(RECIPIENT_ID, DeviceTokenMother.token(), DevicePlatform.ANDROID, false);
        seeder.seedDevice(OTHER_USER_ID, DeviceTokenMother.token(), DevicePlatform.IOS, true);

        var scheduled = schedule(groupId, PushSchedule.now(now));

        assertThat(scheduled).isEqualTo(2);
        assertThat(seeder.pushDeliveries())
                .allSatisfy(delivery -> {
                    assertThat(delivery.groupId()).isEqualTo(groupId);
                    assertThat(delivery.status()).isEqualTo(PushDeliveryStatus.PENDING);
                    assertThat(delivery.attempts()).isZero();
                    assertThat(delivery.lockedAt()).isNull();
                    assertThat(delivery.nextAttemptAt()).isEqualTo(now);
                    assertThat(delivery.firstPendingAt()).isEqualTo(now);
                    assertThat(delivery.createdAt()).isEqualTo(now);
                })
                .extracting(StoredPushDelivery::deviceId)
                .containsExactlyInAnyOrder(phone, tablet);
    }

    @Test
    void shouldMoveThePendingDeliveryOfADeviceToTheNewDueTimeInsteadOfAddingOne() {
        var groupId = seedFollowGroup();
        seedDevice();
        schedule(groupId, PushSchedule.trailing(now, now.plusSeconds(30)));
        var later = now.plusSeconds(10);

        var rescheduled = schedule(groupId, PushSchedule.trailing(later, later.plusSeconds(30)), later);

        assertThat(rescheduled).isEqualTo(1);
        assertThat(seeder.pushDeliveries()).singleElement().satisfies(delivery -> {
            assertThat(delivery.nextAttemptAt()).isEqualTo(later.plusSeconds(30));
            assertThat(delivery.firstPendingAt()).as("the burst start never moves").isEqualTo(now);
        });
    }

    @Test
    void shouldKeepTheDueTimeOfAPendingDeliveryThatIsAlreadyDueOrWaitingForItsBackOff() {
        var groupId = seedFollowGroup();
        var due = seeder.seedPushDelivery(groupId, seedDevice(), PushDeliveryStatus.PENDING, 0, null,
                now.minusSeconds(1), now.minusSeconds(1));
        var backingOff = seeder.seedPushDelivery(groupId, seedDevice(), PushDeliveryStatus.PENDING, 1, null,
                now.plusSeconds(600), now.minusSeconds(60));

        schedule(groupId, PushSchedule.trailing(now, now.plusSeconds(30)));

        assertThat(seeder.pushDelivery(due).nextAttemptAt()).isEqualTo(now.minusSeconds(1));
        assertThat(seeder.pushDelivery(backingOff).nextAttemptAt()).isEqualTo(now.plusSeconds(600));
        assertThat(seeder.pushDeliveries()).hasSize(2);
    }

    @Test
    void shouldAddAPendingDeliveryWhileAnEarlierOneOfTheSameDeviceIsBeingSentOrFinished() {
        var groupId = seedFollowGroup();
        var device = seedDevice();
        seeder.seedPushDelivery(groupId, device, PushDeliveryStatus.PROCESSING, 1, now, now, now);
        seeder.seedPushDelivery(groupId, device, PushDeliveryStatus.SENT, 1, null, now, now);

        schedule(groupId, PushSchedule.trailing(now, now.plusSeconds(30)));

        assertThat(seeder.pushDeliveries()).extracting(StoredPushDelivery::status)
                .containsExactlyInAnyOrder(PushDeliveryStatus.PROCESSING, PushDeliveryStatus.SENT,
                        PushDeliveryStatus.PENDING);
    }

    @Test
    void shouldAllowOnlyOnePendingDeliveryPerGroupAndDevice() {
        var groupId = seedFollowGroup();
        var device = seedDevice();
        seeder.seedPendingPushDelivery(groupId, device);

        assertThatThrownBy(() -> seeder.seedPendingPushDelivery(groupId, device))
                .isInstanceOf(DuplicateKeyException.class)
                .hasMessageContaining("uk_push_deliveries_group_device_pending");
        seeder.seedPendingPushDelivery(groupId, seedDevice());
        seeder.seedPendingPushDelivery(seeder.groupIdOf(seeder.seedNotification(NotificationType.POST_LIKE,
                RECIPIENT_ID, ACTOR_ID, NotificationTarget.post(UUID.randomUUID()), false)), device);
        assertThat(seeder.pushDeliveries()).hasSize(3);
    }

    @Test
    void shouldRefuseToScheduleOrReadTheGroupStatusOutsideTheActivityTransaction() {
        var groupId = seedFollowGroup();

        assertThatThrownBy(() -> pushDeliveryRepository.scheduleForActiveDevices(groupId, PushSchedule.now(now), now))
                .isInstanceOf(IllegalTransactionStateException.class);
        assertThatThrownBy(() -> pushDeliveryRepository.findGroupStatus(groupId))
                .isInstanceOf(IllegalTransactionStateException.class);
    }

    @Test
    void shouldReadTheGroupStatusFromItsLastPushAndItsUnfinishedDeliveries() {
        var groupId = seedFollowGroup();
        var lastPushedAt = now.minusSeconds(40);
        jdbcTemplate.update("UPDATE notification_groups SET last_pushed_at = ? WHERE id = ?",
                Timestamp.from(lastPushedAt), groupId);
        seeder.seedPushDelivery(groupId, seedDevice(), PushDeliveryStatus.PENDING, 0, null, now, now.minusSeconds(5));
        seeder.seedPushDelivery(groupId, seedDevice(), PushDeliveryStatus.PENDING, 0, null, now, now.minusSeconds(9));
        seeder.seedPushDelivery(groupId, seedDevice(), PushDeliveryStatus.SENT, 1, null, now, now.minusSeconds(60));

        var status = transactionTemplate.execute(tx -> pushDeliveryRepository.findGroupStatus(groupId));
        var inFlight = seeder.seedPushDelivery(groupId, seedDevice(), PushDeliveryStatus.PROCESSING, 1, now, now, now);
        var withInFlight = transactionTemplate.execute(tx -> pushDeliveryRepository.findGroupStatus(groupId));
        var unknown = transactionTemplate.execute(tx -> pushDeliveryRepository.findGroupStatus(UUID.randomUUID()));

        assertThat(status).contains(
                new PushGroupStatus(NotificationType.FOLLOW, lastPushedAt, false, now.minusSeconds(9)));
        assertThat(inFlight).isNotNull();
        assertThat(withInFlight).hasValueSatisfying(value -> assertThat(value.deliveryInFlight()).isTrue());
        assertThat(unknown).isEmpty();
    }

    @Test
    void shouldReadANeverPushedGroupWithoutDeliveries() {
        var groupId = seedFollowGroup();

        var status = transactionTemplate.execute(tx -> pushDeliveryRepository.findGroupStatus(groupId));

        assertThat(status).contains(new PushGroupStatus(NotificationType.FOLLOW, null, false, null));
    }

    @Test
    void shouldClaimOnlyDeliveriesDueAtTheGivenTimeAndCountTheAttempt() {
        var groupId = seedFollowGroup();
        var device = seedDevice();
        var due = seeder.seedPushDelivery(groupId, device, PushDeliveryStatus.PENDING, 0, null, now, now);
        var later = seeder.seedPushDelivery(groupId, seedDevice(), PushDeliveryStatus.PENDING, 0, null,
                now.plusSeconds(30), now);
        seeder.seedPushDelivery(groupId, seedDevice(), PushDeliveryStatus.SENT, 1, null,
                now.minusSeconds(60), now.minusSeconds(60));

        var claimed = pushDeliveryRepository.claimNextDue(now, lockedBefore());
        var nothingElse = pushDeliveryRepository.claimNextDue(now, lockedBefore());
        var dueLater = pushDeliveryRepository.claimNextDue(now.plusSeconds(30), lockedBefore());

        assertThat(claimed).hasValueSatisfying(delivery -> {
            assertThat(delivery.id()).isEqualTo(due);
            assertThat(delivery.groupId()).isEqualTo(groupId);
            assertThat(delivery.deviceId()).isEqualTo(device);
            assertThat(delivery.attempts()).isEqualTo(1);
        });
        assertThat(nothingElse).isEmpty();
        assertThat(dueLater).hasValueSatisfying(delivery -> assertThat(delivery.id()).isEqualTo(later));
        assertThat(seeder.pushDelivery(due).status()).isEqualTo(PushDeliveryStatus.PROCESSING);
        assertThat(seeder.pushDelivery(due).lockedAt()).isEqualTo(now);
    }

    @Test
    void shouldReclaimAProcessingDeliveryWhoseLeaseExpiredButNotAFreshOne() {
        var groupId = seedFollowGroup();
        var expired = seeder.seedPushDelivery(groupId, seedDevice(), PushDeliveryStatus.PROCESSING, 1,
                now.minus(LOCK_TIMEOUT.multipliedBy(5)), now.minusSeconds(600), now.minusSeconds(600));
        var fresh = seeder.seedPushDelivery(groupId, seedDevice(), PushDeliveryStatus.PROCESSING, 1,
                now, now.minusSeconds(600), now.minusSeconds(600));

        var claimed = pushDeliveryRepository.claimNextDue(now, lockedBefore());

        assertThat(claimed).hasValueSatisfying(delivery -> {
            assertThat(delivery.id()).isEqualTo(expired);
            assertThat(delivery.attempts()).isEqualTo(2);
        });
        assertThat(pushDeliveryRepository.claimNextDue(now, lockedBefore())).isEmpty();
        assertThat(seeder.pushDelivery(fresh).attempts()).isEqualTo(1);
    }

    @Test
    void shouldSkipADeliveryLockedByAnotherDispatcherInsteadOfWaiting() {
        var groupId = seedFollowGroup();
        var locked = seeder.seedPushDelivery(groupId, seedDevice(), PushDeliveryStatus.PENDING, 0, null,
                now.minusSeconds(120), now.minusSeconds(120));
        var free = seeder.seedPushDelivery(groupId, seedDevice(), PushDeliveryStatus.PENDING, 0, null,
                now.minusSeconds(60), now.minusSeconds(60));

        var claimed = transactionTemplate.execute(status -> {
            jdbcTemplate.queryForObject("SELECT id FROM push_deliveries WHERE id = ? FOR UPDATE", UUID.class, locked);
            return pushDeliveryRepository.claimNextDue(now, lockedBefore());
        });

        assertThat(claimed).hasValueSatisfying(delivery -> assertThat(delivery.id()).isEqualTo(free));
        assertThat(seeder.pushDelivery(locked).status()).isEqualTo(PushDeliveryStatus.PENDING);
    }

    @Test
    void shouldNeverHandTheSameDeliveryToTwoConcurrentClaimers() throws Exception {
        var groupId = seedFollowGroup();
        var seeded = new HashSet<UUID>();
        for (int i = 0; i < 30; i++) {
            seeded.add(seeder.seedPendingPushDelivery(groupId, seedDevice()));
        }
        var barrier = new CyclicBarrier(2);
        Callable<List<UUID>> claimer = () -> {
            barrier.await();
            var claimed = new ArrayList<UUID>();
            var next = pushDeliveryRepository.claimNextDue(now, lockedBefore());
            while (next.isPresent()) {
                claimed.add(next.get().id());
                next = pushDeliveryRepository.claimNextDue(now, lockedBefore());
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
    void shouldClaimOnlyThePendingDueDeliveriesOfTheGivenGroup() {
        var groupId = seedFollowGroup();
        var otherGroupId = seeder.groupIdOf(seeder.seedNotification(NotificationType.FOLLOW, OTHER_USER_ID,
                ACTOR_ID, NotificationTarget.none(), false));
        var own = seeder.seedPushDelivery(groupId, seedDevice(), PushDeliveryStatus.PENDING, 0, null, now, now);
        seeder.seedPushDelivery(otherGroupId, seedDevice(), PushDeliveryStatus.PENDING, 0, null, now, now);
        seeder.seedPushDelivery(groupId, seedDevice(), PushDeliveryStatus.PENDING, 0, null, now.plusSeconds(30), now);

        var claimed = pushDeliveryRepository.claimNextPending(groupId, now);

        assertThat(claimed).hasValueSatisfying(delivery -> assertThat(delivery.id()).isEqualTo(own));
        assertThat(pushDeliveryRepository.claimNextPending(groupId, now)).isEmpty();
    }

    @Test
    void shouldReleaseAClaimOnlyFromItsCurrentOwner() {
        var groupId = seedFollowGroup();
        var deliveryId = seeder.seedPushDelivery(groupId, seedDevice(), PushDeliveryStatus.PENDING, 0, null,
                now.minusSeconds(5), now.minusSeconds(5));
        var firstClaim = pushDeliveryRepository.claimNextDue(now, lockedBefore()).orElseThrow();
        jdbcTemplate.update("UPDATE push_deliveries SET locked_at = ? WHERE id = ?",
                Timestamp.from(now.minus(LOCK_TIMEOUT.multipliedBy(2))), deliveryId);
        var secondClaim = pushDeliveryRepository.claimNextDue(now, lockedBefore()).orElseThrow();
        var nextAttemptAt = now.plusSeconds(30);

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
    void shouldNotPutARetryBackToPendingWhenTheDeviceAlreadyHasANewerPendingDeliveryOfTheGroup() {
        var groupId = seedFollowGroup();
        var device = seedDevice();
        var claimed = claim(seeder.seedPushDelivery(groupId, device, PushDeliveryStatus.PENDING, 0, null,
                now.minusSeconds(5), now.minusSeconds(5)));
        var newer = seeder.seedPushDelivery(groupId, device, PushDeliveryStatus.PENDING, 0, null,
                now.plusSeconds(30), now);

        var retried = pushDeliveryRepository.markForRetry(claimed, now.plusSeconds(30), "throttled");

        assertThat(retried).isFalse();
        assertThat(seeder.pushDelivery(claimed.id()).status()).isEqualTo(PushDeliveryStatus.PROCESSING);
        assertThat(seeder.pushDelivery(newer).status()).isEqualTo(PushDeliveryStatus.PENDING);
        assertThat(pushDeliveryRepository.markSkipped(claimed, "superseded")).isTrue();
    }

    @Test
    void shouldCloseClaimsAsFailedOrSkipped() {
        var groupId = seedFollowGroup();
        var failed = claim(seeder.seedPendingPushDelivery(groupId, seedDevice()));
        var skipped = claim(seeder.seedPendingPushDelivery(groupId, seedDevice()));

        assertThat(pushDeliveryRepository.markFailed(failed, "payload rejected")).isTrue();
        assertThat(pushDeliveryRepository.markSkipped(skipped, "inbox item deleted")).isTrue();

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
    void shouldMarkADeliverySentAndRecordItAsTheLastPushOfItsGroupNeverMovingItBack() {
        var groupId = seedFollowGroup();
        var first = claim(seeder.seedPendingPushDelivery(groupId, seedDevice()));
        var second = claim(seeder.seedPendingPushDelivery(groupId, seedDevice()));
        var sentAt = now.plusSeconds(2);

        pushDeliveryRepository.markSent(first.id(), sentAt);
        pushDeliveryRepository.markSent(second.id(), now.plusSeconds(1));

        var stored = seeder.pushDelivery(first.id());
        assertThat(stored.status()).isEqualTo(PushDeliveryStatus.SENT);
        assertThat(stored.sentAt()).isEqualTo(sentAt);
        assertThat(stored.lockedAt()).isNull();
        assertThat(stored.lastError()).isNull();
        assertThat(seeder.pushDelivery(second.id()).status()).isEqualTo(PushDeliveryStatus.SENT);
        assertThat(seeder.groups()).singleElement()
                .satisfies(group -> assertThat(group.lastPushedAt()).isEqualTo(sentAt));
    }

    @Test
    void shouldRenderTheViewFromTheGroupWithItsActorsTheLatestCommentTheReadStateAndTheDevice() {
        var postId = UUID.randomUUID();
        var firstComment = UUID.randomUUID();
        var latestComment = UUID.randomUUID();
        var bob = UUID.randomUUID();
        seeder.seedUser(ACTOR_ID, "alice", "ACCEPTED");
        seeder.seedUser(bob, "bob", "ACCEPTED");
        seeder.seedComment(firstComment, postId, bob, null, "first");
        seeder.seedComment(latestComment, postId, ACTOR_ID, null, "latest");
        var lastActivityAt = now.minusSeconds(10);
        seeder.seedNotification(NotificationType.POST_COMMENT, RECIPIENT_ID, bob,
                NotificationTarget.comment(postId, firstComment), now.minusSeconds(20), false);
        var latest = seeder.seedNotification(NotificationType.POST_COMMENT, RECIPIENT_ID, ACTOR_ID,
                NotificationTarget.comment(postId, latestComment), lastActivityAt, false);
        var groupId = seeder.groupIdOf(latest);
        seeder.seedNotification(NotificationType.FOLLOW, RECIPIENT_ID, OTHER_USER_ID, NotificationTarget.none(), false);
        seeder.seedNotification(NotificationType.POST_LIKE, RECIPIENT_ID, OTHER_USER_ID,
                NotificationTarget.post(postId), true);
        var token = DeviceTokenMother.token();
        var deviceId = seeder.seedDevice(RECIPIENT_ID, token, DevicePlatform.ANDROID, true);
        var deliveryId = seeder.seedPushDelivery(groupId, deviceId, PushDeliveryStatus.PENDING, 0, null, now,
                now.minusSeconds(5));
        seeder.markGroupRead(groupId, now);

        var view = pushDeliveryRepository.findView(deliveryId).orElseThrow();

        assertThat(view.deliveryId()).isEqualTo(deliveryId);
        assertThat(view.groupId()).isEqualTo(groupId);
        assertThat(view.type()).isEqualTo(NotificationType.POST_COMMENT);
        assertThat(view.recipientId()).isEqualTo(RECIPIENT_ID);
        assertThat(view.actorId()).isEqualTo(ACTOR_ID);
        assertThat(view.actorCount()).isEqualTo(2);
        assertThat(view.actorUsername()).isEqualTo("alice");
        assertThat(view.otherActorUsername()).isEqualTo("bob");
        assertThat(view.postId()).isEqualTo(postId);
        assertThat(view.commentId()).isEqualTo(latestComment);
        assertThat(view.collabId()).isNull();
        assertThat(view.commentPreview()).isEqualTo("latest");
        assertThat(view.lastActivityAt()).isEqualTo(lastActivityAt);
        assertThat(view.readAt()).isEqualTo(now);
        assertThat(view.firstPendingAt()).isEqualTo(now.minusSeconds(5));
        assertThat(view.readSinceFirstPending()).isTrue();
        assertThat(view.unreadCount()).isEqualTo(1);
        assertThat(view.deviceId()).isEqualTo(deviceId);
        assertThat(view.deviceUserId()).isEqualTo(RECIPIENT_ID);
        assertThat(view.token()).isEqualTo(token);
        assertThat(view.platform()).isEqualTo(DevicePlatform.ANDROID);
        assertThat(view.deviceActive()).isTrue();
    }

    @Test
    void shouldLookUpTheOtherActorOnlyForAGroupOfTwoAndReadADeletedActorAsUnknown() {
        var postId = UUID.randomUUID();
        var latestActor = UUID.randomUUID();
        seeder.seedUser(latestActor, "gone", "DELETED");
        for (int i = 0; i < 3; i++) {
            var actor = UUID.randomUUID();
            seeder.seedUser(actor, String.format("user%d", i), "ACCEPTED");
            seeder.seedNotification(NotificationType.POST_LIKE, RECIPIENT_ID, actor, NotificationTarget.post(postId),
                    now.minusSeconds(30 - i), false);
        }
        var groupId = seeder.groupIdOf(seeder.seedNotification(NotificationType.POST_LIKE, RECIPIENT_ID, latestActor,
                NotificationTarget.post(postId), now, false));
        var deliveryId = seeder.seedPendingPushDelivery(groupId, seedDevice());

        var view = pushDeliveryRepository.findView(deliveryId).orElseThrow();

        assertThat(view.actorCount()).isEqualTo(4);
        assertThat(view.actorId()).isEqualTo(latestActor);
        assertThat(view.actorUsername()).isNull();
        assertThat(view.otherActorUsername()).isNull();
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
        var deliveryId = seeder.seedPendingPushDelivery(seeder.groupIdOf(notificationId), seedDevice());

        var view = pushDeliveryRepository.findView(deliveryId).orElseThrow();

        assertThat(seeder.notifications()).hasSize(4);
        assertThat(view.unreadCount()).isEqualTo(1);
        assertThat(view.actorCount()).isEqualTo(3);
    }

    @Test
    void shouldReadTheCollabTitleOfACollabItem() {
        var collabId = UUID.randomUUID();
        seeder.seedCollab(collabId, RECIPIENT_ID);
        var notificationId = seeder.seedNotification(NotificationType.COLLAB_REQUEST, RECIPIENT_ID, ACTOR_ID,
                NotificationTarget.collab(collabId), false);
        var deliveryId = seeder.seedPendingPushDelivery(seeder.groupIdOf(notificationId), seedDevice());

        var view = pushDeliveryRepository.findView(deliveryId).orElseThrow();

        assertThat(view.collabTitle()).isEqualTo("title");
        assertThat(view.actorUsername()).isNull();
        assertThat(view.otherActorUsername()).isNull();
    }

    @Test
    void shouldReadEmptyGroupAndDeviceColumnsOnceTheyAreDeleted() {
        var groupId = seedFollowGroup();
        var deviceId = seedDevice();
        var deliveryId = seeder.seedPendingPushDelivery(groupId, deviceId);
        jdbcTemplate.update("DELETE FROM notifications WHERE group_id = ?", groupId);
        jdbcTemplate.update("DELETE FROM notification_groups WHERE id = ?", groupId);
        jdbcTemplate.update("DELETE FROM user_devices WHERE id = ?", deviceId);

        var view = pushDeliveryRepository.findView(deliveryId).orElseThrow();

        assertThat(view.groupExists()).isFalse();
        assertThat(view.deviceExists()).isFalse();
        assertThat(view.deviceActive()).isFalse();
        assertThat(view.unreadCount()).isZero();
        assertThat(view.actorCount()).isZero();
    }

    @Test
    void shouldDeleteOnlyFinishedDeliveriesCreatedBeforeTheCutoffUpToTheLimit() {
        var groupId = seedFollowGroup();
        var old = now.minus(Duration.ofDays(10));
        var oldSent = seedFinished(groupId, PushDeliveryStatus.SENT, old);
        var oldFailed = seedFinished(groupId, PushDeliveryStatus.FAILED, old);
        var oldSkipped = seedFinished(groupId, PushDeliveryStatus.SKIPPED, old);
        seedFinished(groupId, PushDeliveryStatus.PENDING, old);
        seedFinished(groupId, PushDeliveryStatus.PROCESSING, old);
        seedFinished(groupId, PushDeliveryStatus.SENT, now);
        var cutoff = now.minus(Duration.ofDays(7));

        var firstBatch = pushDeliveryRepository.deleteFinishedBefore(cutoff, 2);
        var secondBatch = pushDeliveryRepository.deleteFinishedBefore(cutoff, 2);

        assertThat(firstBatch).isEqualTo(2);
        assertThat(secondBatch).isEqualTo(1);
        assertThat(seeder.pushDeliveries()).extracting(StoredPushDelivery::id)
                .doesNotContain(oldSent, oldFailed, oldSkipped)
                .hasSize(3);
    }

    private int schedule(UUID groupId, PushSchedule schedule) {
        return schedule(groupId, schedule, now);
    }

    private int schedule(UUID groupId, PushSchedule schedule, Instant at) {
        return transactionTemplate.execute(
                status -> pushDeliveryRepository.scheduleForActiveDevices(groupId, schedule, at));
    }

    private UUID seedFinished(UUID groupId, PushDeliveryStatus status, Instant createdAt) {
        return seeder.seedPushDelivery(groupId, seedDevice(), status, 1, null, createdAt, createdAt);
    }

    private PushDelivery claim(UUID deliveryId) {
        var claimed = pushDeliveryRepository.claimNextDue(now, lockedBefore()).orElseThrow();
        assertThat(claimed.id()).isEqualTo(deliveryId);
        return claimed;
    }

    private UUID seedFollowGroup() {
        return seeder.groupIdOf(seeder.seedNotification(NotificationType.FOLLOW, RECIPIENT_ID, ACTOR_ID,
                NotificationTarget.none(), false));
    }

    private UUID seedDevice() {
        return seeder.seedDevice(RECIPIENT_ID, DeviceTokenMother.token(), DevicePlatform.IOS, true);
    }

    private Instant lockedBefore() {
        return now.minus(LOCK_TIMEOUT);
    }
}
