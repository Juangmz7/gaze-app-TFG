package com.app.notificationservice.push.infrastructure.fcm;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import com.google.firebase.FirebaseApp;
import com.google.firebase.messaging.MessagingErrorCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import com.app.notificationservice.TestcontainersConfiguration;
import com.app.notificationservice.device.domain.enums.DevicePlatform;
import com.app.notificationservice.device.testutil.DeviceTokenMother;
import com.app.notificationservice.notification.application.commands.CreateNotificationCommand;
import com.app.notificationservice.notification.application.usecase.CreateNotificationUseCase;
import com.app.notificationservice.notification.domain.enums.NotificationType;
import com.app.notificationservice.notification.domain.model.valueobj.NotificationTarget;
import com.app.notificationservice.notification.testutil.PostEventMother;
import com.app.notificationservice.push.application.port.PushNotificationSender;
import com.app.notificationservice.push.domain.enums.PushDeliveryStatus;
import com.app.notificationservice.push.infrastructure.config.PushProperties;
import com.app.notificationservice.push.infrastructure.dispatcher.PushDeliveryDispatcher;
import com.app.notificationservice.shared.infrastructure.mapper.JsonMapper;
import com.app.notificationservice.shared.infrastructure.rabbitmq.config.RabbitMQProperties;
import com.app.notificationservice.shared.testutil.NotificationIntegrationSeeder;
import com.app.notificationservice.shared.testutil.StoredPushDelivery;
import com.app.notificationservice.shared.testutil.TestEventPublisher;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * Push enabled end to end: the real FirebasePushNotificationSender builds the FCM message and maps FCM's
 * answers, only the network call is replaced by {@link RecordingFcmGateway}.
 */
@ActiveProfiles("test")
@Import({TestcontainersConfiguration.class, FcmGatewayTestConfiguration.class})
@SpringBootTest(properties = {"notifications.push.enabled=true", "notifications.push.fcm.project-id=test-project"})
class FirebasePushDeliveryIT {

    private static final Duration TIMEOUT = Duration.ofSeconds(20);
    private static final String TASK_EXECUTOR_THREAD_PREFIX = "task-";
    private static final UUID RECIPIENT_ID = UUID.randomUUID();
    private static final UUID ACTOR_ID = UUID.randomUUID();
    private static final UUID POST_ID = UUID.randomUUID();

    @Autowired
    private RecordingFcmGateway gateway;
    @Autowired
    private PushNotificationSender pushNotificationSender;
    @Autowired
    private CreateNotificationUseCase createNotificationUseCase;
    @Autowired
    private PushDeliveryDispatcher pushDeliveryDispatcher;
    @Autowired
    private PushProperties pushProperties;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private RabbitTemplate rabbitTemplate;
    @Autowired
    private JsonMapper jsonMapper;
    @Autowired
    private RabbitMQProperties rabbitMQProperties;

    private NotificationIntegrationSeeder seeder;

    @BeforeEach
    void setUp() {
        seeder = new NotificationIntegrationSeeder(jdbcTemplate);
        seeder.reset();
        gateway.reset();
        seeder.seedUser(ACTOR_ID, "alice", "ACCEPTED");
    }

    @Test
    void shouldSendTheFcmMessageBuiltByTheRealAdapterForALikeConsumedFromRabbitMQ() {
        var token = DeviceTokenMother.fcmToken();
        seeder.seedPost(POST_ID, RECIPIENT_ID);
        seeder.seedDevice(RECIPIENT_ID, token, DevicePlatform.IOS, true);
        var like = PostEventMother.likeCreated(POST_ID, ACTOR_ID);

        new TestEventPublisher(rabbitTemplate, jsonMapper).publish(
                rabbitMQProperties.getExchange().getPost().getEvents(),
                rabbitMQProperties.getRk().getPost().getLike().getCreated(), like);

        await().atMost(TIMEOUT).untilAsserted(() -> assertThat(onlyDelivery().status())
                .isEqualTo(PushDeliveryStatus.SENT));
        var groupId = seeder.notifications().getFirst().groupId();
        var collapseKey = String.format("group:%s", groupId);
        assertThat(pushNotificationSender).isInstanceOf(FirebasePushNotificationSender.class);
        assertThat(gateway.sent()).singleElement().satisfies(sent -> {
            assertThat(sent.transactionActive()).as("transaction open while calling FCM").isFalse();
            assertThat(sent.threadName()).startsWith(TASK_EXECUTOR_THREAD_PREFIX);
            var json = FcmMessageJson.toJson(sent.message());
            assertThat(json.path("token").asString()).isEqualTo(token);
            assertThat(json.path("notification").path("title").asString()).isEqualTo("New like");
            assertThat(json.path("notification").path("body").asString()).isEqualTo("alice liked your post");
            assertThat(json.path("data").path("notificationId").asString()).isEqualTo(groupId.toString());
            assertThat(json.path("data").path("type").asString()).isEqualTo(NotificationType.POST_LIKE.name());
            assertThat(json.path("data").path("category").asString()).isEqualTo("likes");
            assertThat(json.path("data").path("actorCount").asString()).isEqualTo("1");
            assertThat(json.path("data").path("actorId").asString()).isEqualTo(ACTOR_ID.toString());
            assertThat(json.path("data").path("postId").asString()).isEqualTo(POST_ID.toString());
            assertThat(json.path("data").has("commentId")).isFalse();
            assertThat(json.path("android").path("ttl").asString())
                    .isEqualTo(String.format("%ds", pushProperties.getTtl().toSeconds()));
            assertThat(json.path("android").path("collapse_key").asString()).isEqualTo(collapseKey);
            assertThat(json.path("android").path("notification").path("tag").asString()).isEqualTo(collapseKey);
            assertThat(json.path("apns").path("payload").path("aps").path("badge").asInt()).isEqualTo(1);
            assertThat(json.path("apns").path("payload").path("aps").path("thread-id").asString())
                    .isEqualTo(collapseKey);
            assertThat(json.path("apns").path("headers").path("apns-collapse-id").asString()).isEqualTo(collapseKey);
        });
        assertThat(FirebaseApp.getApps()).extracting(FirebaseApp::getName)
                .noneMatch(name -> name.startsWith(FirebaseMessagingGateway.APP_NAME_PREFIX));
    }

    @Test
    void shouldDeactivateTheDeviceWhenFcmSaysTheTokenIsUnregistered() {
        var token = DeviceTokenMother.fcmToken();
        var deviceId = seeder.seedDevice(RECIPIENT_ID, token, DevicePlatform.ANDROID, true);
        gateway.failWith(token, FirebaseMessagingExceptionMother.of(MessagingErrorCode.UNREGISTERED));

        createNotificationUseCase.create(follow());

        await().atMost(TIMEOUT).untilAsserted(() -> assertThat(onlyDelivery().status())
                .isEqualTo(PushDeliveryStatus.FAILED));
        assertThat(onlyDelivery().lastError()).isEqualTo("fcm UNREGISTERED");
        assertThat(seeder.row("user_devices", "id", deviceId).get("active")).isEqualTo(false);
    }

    @Test
    void shouldRetryWithBackOffWhenFcmIsUnavailableAndSendOnceItRecovers() {
        var token = DeviceTokenMother.fcmToken();
        seeder.seedDevice(RECIPIENT_ID, token, DevicePlatform.IOS, true);
        gateway.failWith(token, FirebaseMessagingExceptionMother.of(MessagingErrorCode.UNAVAILABLE));
        var beforeSend = Instant.now();

        createNotificationUseCase.create(follow());

        await().atMost(TIMEOUT).untilAsserted(() -> assertThat(onlyDelivery().lastError())
                .isEqualTo("fcm UNAVAILABLE"));
        var retried = onlyDelivery();
        assertThat(retried.status()).isEqualTo(PushDeliveryStatus.PENDING);
        assertThat(retried.attempts()).isEqualTo(1);
        assertThat(retried.nextAttemptAt()).isAfter(beforeSend.plus(pushProperties.getDispatcher().getInitialBackoff())
                .minusSeconds(1));

        gateway.reset();
        makeDue(retried.id());
        pushDeliveryDispatcher.dispatch();

        assertThat(onlyDelivery().status()).isEqualTo(PushDeliveryStatus.SENT);
        assertThat(onlyDelivery().attempts()).isEqualTo(2);
    }

    @Test
    void shouldRetryWhenTheFcmCallTimesOut() {
        var token = DeviceTokenMother.fcmToken();
        seeder.seedDevice(RECIPIENT_ID, token, DevicePlatform.ANDROID, true);
        gateway.failWith(token, FirebaseMessagingExceptionMother.timeout());

        createNotificationUseCase.create(follow());

        await().atMost(TIMEOUT).untilAsserted(() -> assertThat(onlyDelivery().attempts()).isEqualTo(1));
        await().atMost(TIMEOUT).untilAsserted(() -> assertThat(onlyDelivery().status())
                .isEqualTo(PushDeliveryStatus.PENDING));
        assertThat(onlyDelivery().lastError()).startsWith(FcmErrorMapper.IO_REASON_PREFIX);
    }

    @Test
    void shouldFailTheDeliveryButKeepTheDeviceWhenFcmRejectsTheMessage() {
        var token = DeviceTokenMother.fcmToken();
        var deviceId = seeder.seedDevice(RECIPIENT_ID, token, DevicePlatform.IOS, true);
        gateway.failWith(token, FirebaseMessagingExceptionMother.of(MessagingErrorCode.INVALID_ARGUMENT));

        createNotificationUseCase.create(follow());

        await().atMost(TIMEOUT).untilAsserted(() -> assertThat(onlyDelivery().status())
                .isEqualTo(PushDeliveryStatus.FAILED));
        assertThat(onlyDelivery().lastError()).isEqualTo("fcm INVALID_ARGUMENT");
        assertThat(seeder.row("user_devices", "id", deviceId).get("active")).isEqualTo(true);
    }

    @Test
    void shouldDeactivateADeviceRegisteredWithAnExpoTokenWithoutCallingFcm() {
        var deviceId = seeder.seedDevice(RECIPIENT_ID, DeviceTokenMother.token(), DevicePlatform.ANDROID, true);

        createNotificationUseCase.create(follow());

        await().atMost(TIMEOUT).untilAsserted(() -> assertThat(onlyDelivery().status())
                .isEqualTo(PushDeliveryStatus.FAILED));
        assertThat(onlyDelivery().lastError()).isEqualTo(FirebasePushNotificationSender.EXPO_TOKEN_REASON);
        assertThat(seeder.row("user_devices", "id", deviceId).get("active")).isEqualTo(false);
        assertThat(gateway.sent()).isEmpty();
    }

    private StoredPushDelivery onlyDelivery() {
        assertThat(seeder.pushDeliveries()).hasSize(1);
        return seeder.pushDeliveries().getFirst();
    }

    private CreateNotificationCommand follow() {
        return new CreateNotificationCommand(UUID.randomUUID(), UUID.randomUUID(), Instant.now(),
                NotificationType.FOLLOW, RECIPIENT_ID, ACTOR_ID, NotificationTarget.none());
    }

    private void makeDue(UUID deliveryId) {
        jdbcTemplate.update("UPDATE push_deliveries SET next_attempt_at = ? WHERE id = ?",
                Timestamp.from(Instant.now().minusSeconds(1)), deliveryId);
    }
}
