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
import com.app.notificationservice.notification.infrastructure.events.UserDeletedEvent;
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
class UserSlowEventsRabbitMQListenerIT {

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
    void shouldMarkTheUserDeletedAndRemoveTheNotificationsTheyReceivedOrCausedOnce() {
        seeder.seedUser(USER_ID, "alice", "ACCEPTED");
        seeder.seedNotification(NotificationType.FOLLOW, USER_ID, OTHER_USER_ID, NotificationTarget.none(), true);
        seeder.seedNotification(NotificationType.POST_LIKE, OTHER_USER_ID, USER_ID,
                NotificationTarget.post(UUID.randomUUID()), false);
        var kept = seeder.seedNotification(NotificationType.FOLLOW, OTHER_USER_ID, THIRD_USER_ID,
                NotificationTarget.none(), false);
        var event = UserEventMother.deleted(USER_ID);

        publishAndAwait(userRk().getDeleted(), event);
        publishAndAwait(userRk().getDeleted(), event);

        assertThat(seeder.notificationIds()).containsExactly(kept);
        assertThat(seeder.row("users", "user_id", USER_ID)).containsEntry("account_status", "DELETED");
        assertThat(seeder.processedEvents(event.id())).isEqualTo(1);
    }

    @Test
    void shouldRemoveTheBlock() {
        seeder.seedBlock(USER_ID, OTHER_USER_ID);
        seeder.seedBlock(OTHER_USER_ID, USER_ID);

        publishAndAwait(userRk().getBlock().getDeleted(), UserEventMother.unblocked(USER_ID, OTHER_USER_ID));

        assertThat(seeder.count("blocks")).isEqualTo(1);
    }

    @Test
    void shouldRemoveTheFollowNotificationOnUnfollowEvenWhenRead() {
        seeder.seedNotification(NotificationType.FOLLOW, OTHER_USER_ID, USER_ID, NotificationTarget.none(), true);
        var kept = seeder.seedNotification(NotificationType.FOLLOW, OTHER_USER_ID, THIRD_USER_ID,
                NotificationTarget.none(), false);

        publishAndAwait(userRk().getFollow().getDeleted(), UserEventMother.unfollowed(USER_ID, OTHER_USER_ID));

        assertThat(seeder.notificationIds()).containsExactly(kept);
    }

    @Test
    void shouldSendAnEventWithoutEnvelopeToTheDlqWithoutSideEffects() {
        seeder.seedUser(USER_ID, "alice", "ACCEPTED");
        var withoutId = UserDeletedEvent.builder().correlationId(UUID.randomUUID())
                .occurredAt(NotificationIntegrationSeeder.now()).userId(USER_ID).build();

        publisher.publish(exchange(), userRk().getDeleted(), withoutId, UUID.randomUUID(), UUID.randomUUID());

        awaitDlqMessages(1);
        assertThat(seeder.row("users", "user_id", USER_ID)).containsEntry("account_status", "ACCEPTED");
        assertThat(seeder.processedEvents()).isZero();
    }

    private void publishAndAwait(String routingKey, EventMessage event) {
        publisher.publish(exchange(), routingKey, event);
        var barrier = UserEventMother.unblocked(UUID.randomUUID(), UUID.randomUUID());
        publisher.publish(exchange(), userRk().getBlock().getDeleted(), barrier);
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
        return rabbitMQProperties.getQueue().getUser().getSlow() + ".dlq";
    }

    private RabbitMQProperties.RoutingKeys.UserKeys userRk() {
        return rabbitMQProperties.getRk().getUser();
    }
}
