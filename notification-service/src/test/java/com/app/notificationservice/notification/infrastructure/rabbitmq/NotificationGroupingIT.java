package com.app.notificationservice.notification.infrastructure.rabbitmq;

import java.time.Duration;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import com.app.notificationservice.TestcontainersConfiguration;
import com.app.notificationservice.notification.domain.enums.NotificationType;
import com.app.notificationservice.notification.testutil.PostEventMother;
import com.app.notificationservice.notification.testutil.UserEventMother;
import com.app.notificationservice.shared.infrastructure.events.EventMessage;
import com.app.notificationservice.shared.infrastructure.mapper.JsonMapper;
import com.app.notificationservice.shared.infrastructure.rabbitmq.config.RabbitMQProperties;
import com.app.notificationservice.shared.testutil.NotificationIntegrationSeeder;
import com.app.notificationservice.shared.testutil.StoredNotification;
import com.app.notificationservice.shared.testutil.StoredNotificationGroup;
import com.app.notificationservice.shared.testutil.TestEventPublisher;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.awaitility.Awaitility.await;

/**
 * The inbox groups end to end: real events through RabbitMQ and the listeners keep notification_groups
 * consistent with the notifications they create and remove (likes, redelivery, unlike, block, deleted
 * post, deleted comment).
 */
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class NotificationGroupingIT {

    private static final Duration TIMEOUT = Duration.ofSeconds(20);

    private static final UUID OWNER_ID = UUID.randomUUID();
    private static final UUID ACTOR_A = UUID.randomUUID();
    private static final UUID ACTOR_B = UUID.randomUUID();
    private static final UUID ACTOR_C = UUID.randomUUID();
    private static final UUID ACTOR_D = UUID.randomUUID();
    private static final UUID POST_ID = UUID.randomUUID();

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
        seeder.seedPost(POST_ID, OWNER_ID);
    }

    @Test
    void shouldKeepTheLikeItemConsistentThroughLikesRedeliveryUnlikeAndANewLike() {
        likeAndAwait(ACTOR_A);
        likeAndAwait(ACTOR_B);
        var likeOfC = PostEventMother.likeCreated(POST_ID, ACTOR_C);
        publishPostEventAndAwait(postRk().getLike().getCreated(), likeOfC);
        publishPostEventAndAwait(postRk().getLike().getCreated(), likeOfC);

        assertThat(onlyGroup()).satisfies(group -> {
            assertThat(group.type()).isEqualTo(NotificationType.POST_LIKE);
            assertThat(group.recipientId()).isEqualTo(OWNER_ID);
            assertThat(group.latestActorId()).isEqualTo(ACTOR_C);
            assertThat(group.actorCount()).isEqualTo(3);
            assertThat(group.lastActivityAt()).isEqualTo(likeOfC.occurredAt());
            assertThat(group.unread()).isTrue();
        });

        var readAt = NotificationIntegrationSeeder.now();
        seeder.markGroupRead(onlyGroup().id(), readAt);
        var unlikeOfC = PostEventMother.likeDeleted(POST_ID, ACTOR_C);
        publishPostEventAndAwait(postRk().getLike().getDeleted(), unlikeOfC);
        publishPostEventAndAwait(postRk().getLike().getDeleted(), unlikeOfC);

        assertThat(onlyGroup()).satisfies(group -> {
            assertThat(group.latestActorId()).isEqualTo(ACTOR_B);
            assertThat(group.actorCount()).isEqualTo(2);
            assertThat(group.readAt()).isEqualTo(readAt);
        });

        likeAndAwait(ACTOR_D);

        assertThat(onlyGroup()).satisfies(group -> {
            assertThat(group.latestActorId()).isEqualTo(ACTOR_D);
            assertThat(group.actorCount()).isEqualTo(3);
            assertThat(group.unread()).isTrue();
        });

        unlikeAndAwait(ACTOR_A);
        unlikeAndAwait(ACTOR_B);
        unlikeAndAwait(ACTOR_D);

        assertThat(seeder.groups()).isEmpty();
        assertThat(seeder.notifications()).isEmpty();
    }

    @Test
    void shouldRecomputeOrDeleteTheItemsOfABlockedActor() {
        likeAndAwait(ACTOR_A);
        likeAndAwait(ACTOR_B);
        publishUserEventAndAwait(userRk().getFollow().getCreated(), UserEventMother.followed(ACTOR_A, OWNER_ID));
        assertThat(seeder.groups()).hasSize(2);

        publishUserEventAndAwait(userRk().getBlock().getCreated(), UserEventMother.blocked(OWNER_ID, ACTOR_A));

        assertThat(seeder.notifications()).extracting(StoredNotification::actorId).containsExactly(ACTOR_B);
        assertThat(seeder.groups()).singleElement().satisfies(group -> {
            assertThat(group.type()).isEqualTo(NotificationType.POST_LIKE);
            assertThat(group.actorCount()).isEqualTo(1);
            assertThat(group.latestActorId()).isEqualTo(ACTOR_B);
        });
    }

    @Test
    void shouldDeleteEveryItemOfADeletedPostAndKeepTheOthers() {
        var otherPost = UUID.randomUUID();
        seeder.seedPost(otherPost, OWNER_ID);
        likeAndAwait(ACTOR_A);
        likeAndAwait(ACTOR_B);
        publishPostEventAndAwait(commentRk().getCreated(),
                PostEventMother.commentCreated(UUID.randomUUID(), POST_ID, ACTOR_C, null));
        publishPostEventAndAwait(postRk().getLike().getCreated(), PostEventMother.likeCreated(otherPost, ACTOR_A));
        assertThat(seeder.groups()).hasSize(3);

        publishPostEventAndAwait(postRk().getDeleted(), PostEventMother.postDeleted(POST_ID, OWNER_ID));

        assertThat(seeder.groups()).singleElement().satisfies(group -> {
            assertThat(group.postId()).isEqualTo(otherPost);
            assertThat(group.actorCount()).isEqualTo(1);
        });
    }

    @Test
    void shouldGroupRepliesToTheSameCommentAndDeleteTheItemWithThatComment() {
        var commentId = UUID.randomUUID();
        var firstReply = UUID.randomUUID();
        var secondReply = UUID.randomUUID();
        publishPostEventAndAwait(commentRk().getCreated(),
                PostEventMother.commentCreated(commentId, POST_ID, ACTOR_A, null));
        publishPostEventAndAwait(commentRk().getCreated(),
                PostEventMother.commentCreated(firstReply, POST_ID, ACTOR_B, commentId));
        publishPostEventAndAwait(commentRk().getCreated(),
                PostEventMother.commentCreated(secondReply, POST_ID, ACTOR_C, commentId));

        assertThat(seeder.groups())
                .extracting(StoredNotificationGroup::type, StoredNotificationGroup::recipientId,
                        StoredNotificationGroup::actorCount, StoredNotificationGroup::commentId)
                .containsExactlyInAnyOrder(
                        tuple(NotificationType.COMMENT_REPLY, ACTOR_A, 2, secondReply),
                        tuple(NotificationType.POST_COMMENT, OWNER_ID, 3, secondReply));

        publishPostEventAndAwait(commentRk().getDeleted(), PostEventMother.commentDeleted(commentId, POST_ID, ACTOR_A));

        assertThat(seeder.groups()).singleElement().satisfies(group -> {
            assertThat(group.type()).isEqualTo(NotificationType.POST_COMMENT);
            assertThat(group.actorCount()).isEqualTo(2);
            assertThat(group.commentId()).isEqualTo(secondReply);
        });
    }

    private void likeAndAwait(UUID actorId) {
        publishPostEventAndAwait(postRk().getLike().getCreated(), PostEventMother.likeCreated(POST_ID, actorId));
    }

    private void unlikeAndAwait(UUID actorId) {
        publishPostEventAndAwait(postRk().getLike().getDeleted(), PostEventMother.likeDeleted(POST_ID, actorId));
    }

    private StoredNotificationGroup onlyGroup() {
        var groups = seeder.groups();
        assertThat(groups).hasSize(1);
        return groups.getFirst();
    }

    /* Each queue has one consumer handling messages in order: a later barrier proves the event was handled. */
    private void publishPostEventAndAwait(String routingKey, EventMessage event) {
        var exchange = rabbitMQProperties.getExchange().getPost().getEvents();
        publisher.publish(exchange, routingKey, event);
        var barrier = PostEventMother.postCreated(UUID.randomUUID(), UUID.randomUUID());
        publisher.publish(exchange, postRk().getCreated(), barrier);
        await().atMost(TIMEOUT).until(() -> seeder.processedEvents(barrier.id()) == 1);
    }

    private void publishUserEventAndAwait(String routingKey, EventMessage event) {
        var exchange = rabbitMQProperties.getExchange().getUser().getEvents();
        publisher.publish(exchange, routingKey, event);
        var barrier = UserEventMother.registered(UUID.randomUUID(), "barrier");
        publisher.publish(exchange, userRk().getRegistered(), barrier);
        await().atMost(TIMEOUT).until(() -> seeder.processedEvents(barrier.id()) == 1);
    }

    private RabbitMQProperties.RoutingKeys.PostKeys postRk() {
        return rabbitMQProperties.getRk().getPost();
    }

    private RabbitMQProperties.RoutingKeys.CommentKeys commentRk() {
        return rabbitMQProperties.getRk().getPost().getComment();
    }

    private RabbitMQProperties.RoutingKeys.UserKeys userRk() {
        return rabbitMQProperties.getRk().getUser();
    }
}
