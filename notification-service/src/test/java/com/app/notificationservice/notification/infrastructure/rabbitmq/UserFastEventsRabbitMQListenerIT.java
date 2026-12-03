package com.app.notificationservice.notification.infrastructure.rabbitmq;

import java.time.Duration;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import com.app.notificationservice.TestcontainersConfiguration;
import com.app.notificationservice.notification.domain.enums.NotificationType;
import com.app.notificationservice.notification.domain.model.valueobj.NotificationTarget;
import com.app.notificationservice.notification.infrastructure.events.UserFollowedEvent;
import com.app.notificationservice.notification.testutil.UserEventMother;
import com.app.notificationservice.shared.infrastructure.events.EventMessage;
import com.app.notificationservice.shared.infrastructure.mapper.JsonMapper;
import com.app.notificationservice.shared.infrastructure.rabbitmq.config.RabbitMQProperties;
import com.app.notificationservice.shared.testutil.NotificationIntegrationSeeder;
import com.app.notificationservice.shared.testutil.TestEventPublisher;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class UserFastEventsRabbitMQListenerIT {

    private static final Duration TIMEOUT = Duration.ofSeconds(20);

    private static final UUID USER_ID = UUID.randomUUID();
    private static final UUID OTHER_USER_ID = UUID.randomUUID();
    private static final UUID THIRD_USER_ID = UUID.randomUUID();

    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private RabbitTemplate rabbitTemplate;
    @Autowired
    private JsonMapper jsonMapper;
    @Autowired
    private RabbitMQProperties rabbitMQProperties;
    @Autowired
    private AmqpAdmin amqpAdmin;

    private NotificationIntegrationSeeder seeder;
    private TestEventPublisher publisher;

    @BeforeEach
    void setUp() {
        seeder = new NotificationIntegrationSeeder(jdbcTemplate);
        publisher = new TestEventPublisher(rabbitTemplate, jsonMapper);
        seeder.reset();
        amqpAdmin.purgeQueue(dlq(), false);
    }

    @Test
    void shouldProjectARegisteredUserAsAcceptedOnce() {
        var event = UserEventMother.registered(USER_ID, "alice");

        publishAndAwait(userRk().getRegistered(), event);
        publishAndAwait(userRk().getRegistered(), event);

        assertThat(seeder.row("users", "user_id", USER_ID))
                .containsEntry("username", "alice")
                .containsEntry("account_status", "ACCEPTED")
                .containsEntry("picture_url", null);
        assertThat(seeder.processedEvents(event.id())).isEqualTo(1);
    }

    @Test
    void shouldKeepTheNewestUsernameAndPictureWhenAnOlderUpdateArrivesLater() {
        publishAndAwait(userRk().getRegistered(), UserEventMother.registered(USER_ID, "alice"));
        var newer = UserEventMother.updated(USER_ID, "alice.new", "https://blob.example/avatars/new.jpg",
                NotificationIntegrationSeeder.now());
        var older = UserEventMother.updated(USER_ID, "alice.old", "https://blob.example/avatars/old.jpg",
                newer.occurredAt().minusSeconds(60));

        publishAndAwait(userRk().getUpdated(), newer);
        publishAndAwait(userRk().getUpdated(), older);

        assertThat(seeder.row("users", "user_id", USER_ID))
                .containsEntry("username", "alice.new")
                .containsEntry("picture_url", "https://blob.example/avatars/new.jpg");
    }

    @Test
    void shouldNotifyTheFollowedUserOnceWhenTheFollowIsDeliveredTwice() {
        var follow = UserEventMother.followed(USER_ID, OTHER_USER_ID);

        publishAndAwait(userRk().getFollow().getCreated(), follow);
        publishAndAwait(userRk().getFollow().getCreated(), follow);

        assertThat(seeder.notifications()).singleElement().satisfies(notification -> {
            assertThat(notification.type()).isEqualTo(NotificationType.FOLLOW);
            assertThat(notification.recipientId()).isEqualTo(OTHER_USER_ID);
            assertThat(notification.actorId()).isEqualTo(USER_ID);
            assertThat(notification.postId()).isNull();
        });
        assertThat(seeder.processedEvents(follow.id())).isEqualTo(1);
    }

    @Test
    void shouldNotNotifyAFollowAcrossABlock() {
        seeder.seedBlock(OTHER_USER_ID, USER_ID);

        publishAndAwait(userRk().getFollow().getCreated(), UserEventMother.followed(USER_ID, OTHER_USER_ID));

        assertThat(seeder.notifications()).isEmpty();
    }

    @Test
    void shouldStoreTheBlockAndRemoveTheNotificationsBetweenBothUsersInBothDirections() {
        var postId = UUID.randomUUID();
        seeder.seedNotification(NotificationType.FOLLOW, OTHER_USER_ID, USER_ID, NotificationTarget.none(), true);
        seeder.seedNotification(NotificationType.POST_LIKE, USER_ID, OTHER_USER_ID, NotificationTarget.post(postId),
                false);
        var kept = seeder.seedNotification(NotificationType.FOLLOW, USER_ID, THIRD_USER_ID, NotificationTarget.none(),
                false);
        var block = UserEventMother.blocked(USER_ID, OTHER_USER_ID);

        publishAndAwait(userRk().getBlock().getCreated(), block);

        assertThat(seeder.notificationIds()).containsExactly(kept);
        assertThat(seeder.count("blocks")).isEqualTo(1);
    }

    @Test
    void shouldSendAFollowOfAUserWithThemselvesToTheDlqWithoutSideEffects() {
        var selfFollow = UserEventMother.followed(USER_ID, USER_ID);

        publisher.publish(exchange(), userRk().getFollow().getCreated(), selfFollow);

        awaitDlqMessages(1);
        assertThat(seeder.notifications()).isEmpty();
        assertThat(seeder.processedEvents()).isZero();
    }

    @Test
    void shouldSendAnUnknownTypeIdToTheDlqWithoutSideEffects() {
        publisher.publishRaw(exchange(), userRk().getRegistered(), "{}", "UserTeleportedEvent", UUID.randomUUID(),
                UUID.randomUUID());

        awaitDlqMessages(1);
        assertThat(seeder.processedEvents()).isZero();
        assertThat(seeder.count("users")).isZero();
    }

    @Test
    void shouldSendAMalformedPayloadToTheDlqWithoutSideEffects() {
        publisher.publishRaw(exchange(), userRk().getFollow().getCreated(), "not json",
                UserFollowedEvent.class.getSimpleName(), UUID.randomUUID(), UUID.randomUUID());

        awaitDlqMessages(1);
        assertThat(seeder.processedEvents()).isZero();
    }

    private void publishAndAwait(String routingKey, EventMessage event) {
        publisher.publish(exchange(), routingKey, event);
        var barrier = UserEventMother.registered(UUID.randomUUID(), "barrier");
        publisher.publish(exchange(), userRk().getRegistered(), barrier);
        await().atMost(TIMEOUT).until(() -> seeder.processedEvents(barrier.id()) == 1);
    }

    private void awaitDlqMessages(int expected) {
        await().atMost(TIMEOUT).until(() -> {
            var info = amqpAdmin.getQueueInfo(dlq());
            return info != null && info.getMessageCount() == expected;
        });
    }

    private String exchange() {
        return rabbitMQProperties.getExchange().getUser().getEvents();
    }

    private String dlq() {
        return rabbitMQProperties.getQueue().getUser().getFast() + ".dlq";
    }

    private RabbitMQProperties.RoutingKeys.UserKeys userRk() {
        return rabbitMQProperties.getRk().getUser();
    }
}
