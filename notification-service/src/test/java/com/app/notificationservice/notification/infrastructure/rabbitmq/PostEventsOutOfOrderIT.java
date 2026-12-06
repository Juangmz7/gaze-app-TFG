package com.app.notificationservice.notification.infrastructure.rabbitmq;

import java.time.Duration;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import com.app.notificationservice.TestcontainersConfiguration;
import com.app.notificationservice.notification.domain.enums.NotificationType;
import com.app.notificationservice.notification.testutil.PostEventMother;
import com.app.notificationservice.shared.infrastructure.mapper.JsonMapper;
import com.app.notificationservice.shared.infrastructure.rabbitmq.config.RabbitMQProperties;
import com.app.notificationservice.shared.testutil.NotificationIntegrationSeeder;
import com.app.notificationservice.shared.testutil.TestEventPublisher;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * A like that reaches one consumer before the post is projected is retried in place while another
 * consumer (another replica in production) projects the PostCreatedEvent; the retry then creates the
 * notification. Two consumers with prefetch 1 let the second message bypass the one being retried.
 */
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "spring.rabbitmq.listener.simple.concurrency=2",
        "spring.rabbitmq.listener.simple.prefetch=1"
})
@ExtendWith(OutputCaptureExtension.class)
class PostEventsOutOfOrderIT {

    private static final Duration TIMEOUT = Duration.ofSeconds(30);

    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private RabbitTemplate rabbitTemplate;
    @Autowired
    private JsonMapper jsonMapper;
    @Autowired
    private RabbitMQProperties rabbitMQProperties;

    private NotificationIntegrationSeeder seeder;
    private TestEventPublisher publisher;

    @BeforeEach
    void setUp() {
        seeder = new NotificationIntegrationSeeder(jdbcTemplate);
        publisher = new TestEventPublisher(rabbitTemplate, jsonMapper);
        seeder.reset();
    }

    @Test
    void shouldRetryALikeThatArrivesBeforeItsPostAndCreateTheNotificationOnceThePostIsProjected(
            CapturedOutput output) {
        var postId = UUID.randomUUID();
        var ownerId = UUID.randomUUID();
        var likerId = UUID.randomUUID();
        var like = PostEventMother.likeCreated(postId, likerId);
        var postCreated = PostEventMother.postCreated(postId, ownerId);

        publisher.publish(exchange(), postRk().getLike().getCreated(), like);
        await().atMost(TIMEOUT).until(() -> output.getOut().contains(
                String.format("Post %s not in the read model yet, POST_LIKE will be retried", postId)));
        publisher.publish(exchange(), postRk().getCreated(), postCreated);

        await().atMost(TIMEOUT).until(() -> seeder.processedEvents(like.id()) == 1);
        assertThat(seeder.notifications()).singleElement().satisfies(notification -> {
            assertThat(notification.type()).isEqualTo(NotificationType.POST_LIKE);
            assertThat(notification.recipientId()).isEqualTo(ownerId);
            assertThat(notification.actorId()).isEqualTo(likerId);
        });
        assertThat(seeder.processedEvents(postCreated.id())).isEqualTo(1);
    }

    private String exchange() {
        return rabbitMQProperties.getExchange().getPost().getEvents();
    }

    private RabbitMQProperties.RoutingKeys.PostKeys postRk() {
        return rabbitMQProperties.getRk().getPost();
    }
}
