package com.app.notificationservice.notification.infrastructure.rabbitmq;

import java.time.Duration;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;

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
import com.app.notificationservice.notification.infrastructure.events.CommentUpdatedEvent;
import com.app.notificationservice.notification.infrastructure.events.PostLikeCreatedEvent;
import com.app.notificationservice.notification.testutil.PostEventMother;
import com.app.notificationservice.shared.infrastructure.events.EventMessage;
import com.app.notificationservice.shared.infrastructure.mapper.JsonMapper;
import com.app.notificationservice.shared.infrastructure.rabbitmq.config.RabbitMQProperties;
import com.app.notificationservice.shared.testutil.NotificationIntegrationSeeder;
import com.app.notificationservice.shared.testutil.StoredNotification;
import com.app.notificationservice.shared.testutil.TestEventPublisher;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.awaitility.Awaitility.await;

@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class PostEventsRabbitMQListenerIT {

    private static final Duration TIMEOUT = Duration.ofSeconds(20);

    private static final UUID OWNER_ID = UUID.randomUUID();
    private static final UUID ACTOR_ID = UUID.randomUUID();
    private static final UUID OTHER_USER_ID = UUID.randomUUID();
    private static final UUID POST_ID = UUID.randomUUID();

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
    @Autowired
    private PostEventsRabbitMQListener postEventsRabbitMQListener;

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
    void shouldProjectACreatedPostWithItsOwnerCaptionAndFirstMediaCoverOnce() {
        var event = PostEventMother.postCreated(POST_ID, OWNER_ID);

        publishAndAwait(postRk().getCreated(), event);
        publishAndAwait(postRk().getCreated(), event);

        var post = seeder.row("posts", "post_id", POST_ID);
        assertThat(post).containsEntry("owner_id", OWNER_ID)
                .containsEntry("caption", "Golden hour")
                .containsEntry("cover_thumbnail_url", PostEventMother.COVER_THUMBNAIL)
                .containsEntry("deleted", false);
        assertThat(seeder.processedEvents(event.id())).isEqualTo(1);
    }

    @Test
    void shouldApplyAPostUpdateAndIgnoreAnOlderOneDeliveredLater() {
        publishAndAwait(postRk().getCreated(), PostEventMother.postCreated(POST_ID, OWNER_ID));
        var newer = PostEventMother.postUpdated(
                POST_ID, OWNER_ID, "Edited caption", NotificationIntegrationSeeder.now());
        var older = PostEventMother.postUpdated(
                POST_ID, OWNER_ID, "Stale caption", newer.occurredAt().minusSeconds(30));

        publishAndAwait(postRk().getUpdated(), newer);
        publishAndAwait(postRk().getUpdated(), older);

        assertThat(seeder.row("posts", "post_id", POST_ID)).containsEntry("caption", "Edited caption");
    }

    @Test
    void shouldProjectTheCollabOwnerAndItsCurrentTitle() {
        var collabId = UUID.randomUUID();

        publishAndAwait(postRk().getCollab().getOpened().getPostCreated(),
                PostEventMother.collabOpened(collabId, OWNER_ID, "Band"));
        publishAndAwait(postRk().getCollab().getClosed(), PostEventMother.collabClosed(collabId, OWNER_ID, "Band 2"));

        assertThat(seeder.row("collabs", "collab_id", collabId))
                .containsEntry("owner_id", OWNER_ID)
                .containsEntry("title", "Band 2")
                .containsEntry("status", "CLOSED")
                .containsEntry("deleted", false);
    }

    @Test
    void shouldNotifyThePostOwnerOfALikeExactlyOnceWhenDeliveredTwice() {
        seeder.seedPost(POST_ID, OWNER_ID);
        var like = PostEventMother.likeCreated(POST_ID, ACTOR_ID);

        publishAndAwait(postRk().getLike().getCreated(), like);
        publishAndAwait(postRk().getLike().getCreated(), like);

        assertThat(seeder.notifications()).singleElement().satisfies(notification -> {
            assertThat(notification.type()).isEqualTo(NotificationType.POST_LIKE);
            assertThat(notification.recipientId()).isEqualTo(OWNER_ID);
            assertThat(notification.actorId()).isEqualTo(ACTOR_ID);
            assertThat(notification.postId()).isEqualTo(POST_ID);
            assertThat(notification.sourceEventId()).isEqualTo(like.id());
            assertThat(notification.createdAt()).isEqualTo(like.occurredAt());
            assertThat(seeder.groupOf(notification.id()).unread()).isTrue();
        });
        assertThat(seeder.processedEvents(like.id())).isEqualTo(1);
    }

    @Test
    void shouldDeleteTheLikeNotificationOnUnlikeEvenWhenReadAndCreateANewOneOnRelike() {
        seeder.seedPost(POST_ID, OWNER_ID);
        var read = seeder.seedNotification(NotificationType.POST_LIKE, OWNER_ID, ACTOR_ID,
                NotificationTarget.post(POST_ID), true);
        var otherLiker = seeder.seedNotification(NotificationType.POST_LIKE, OWNER_ID, OTHER_USER_ID,
                NotificationTarget.post(POST_ID), false);

        publishAndAwait(postRk().getLike().getDeleted(), PostEventMother.likeDeleted(POST_ID, ACTOR_ID));

        assertThat(seeder.notificationIds()).containsExactly(otherLiker);

        publishAndAwait(postRk().getLike().getCreated(), PostEventMother.likeCreated(POST_ID, ACTOR_ID));

        assertThat(seeder.notifications())
                .extracting(StoredNotification::actorId)
                .containsExactlyInAnyOrder(OTHER_USER_ID, ACTOR_ID);
        assertThat(seeder.notificationIds()).doesNotContain(read);
    }

    @Test
    void shouldNotNotifyAcrossABlockTheActorThemselvesOrADeletedRecipient() {
        seeder.seedPost(POST_ID, OWNER_ID);
        seeder.seedBlock(OWNER_ID, ACTOR_ID);
        var deletedOwnerPost = UUID.randomUUID();
        var deletedOwner = UUID.randomUUID();
        seeder.seedUser(deletedOwner, null, "DELETED");
        seeder.seedPost(deletedOwnerPost, deletedOwner);

        publishAndAwait(postRk().getLike().getCreated(), PostEventMother.likeCreated(POST_ID, ACTOR_ID));
        publishAndAwait(postRk().getLike().getCreated(), PostEventMother.likeCreated(POST_ID, OWNER_ID));
        publishAndAwait(postRk().getLike().getCreated(), PostEventMother.likeCreated(deletedOwnerPost, ACTOR_ID));

        assertThat(seeder.notifications()).isEmpty();
    }

    @Test
    void shouldCreateExactlyOneNotificationForConcurrentDuplicateDeliveries() throws Exception {
        seeder.seedPost(POST_ID, OWNER_ID);
        var like = PostEventMother.likeCreated(POST_ID, ACTOR_ID);
        var barrier = new CyclicBarrier(2);

        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = CompletableFuture.runAsync(() -> deliverAfter(barrier, like), executor);
            var second = CompletableFuture.runAsync(() -> deliverAfter(barrier, like), executor);
            CompletableFuture.allOf(first, second).get();
        }

        assertThat(seeder.notifications()).hasSize(1);
        assertThat(seeder.processedEvents(like.id())).isEqualTo(1);
    }

    @Test
    void shouldNotifyThePostOwnerOfACommentAndTheRepliedAuthorOfAReplyButNeverTheReplier() {
        seeder.seedPost(POST_ID, OWNER_ID);
        var commentId = UUID.randomUUID();
        var replyId = UUID.randomUUID();

        var comment = PostEventMother.commentCreated(commentId, POST_ID, ACTOR_ID, null);
        var reply = PostEventMother.commentCreated(replyId, POST_ID, OTHER_USER_ID, commentId);

        publishAndAwait(commentRk().getCreated(), comment);
        publishAndAwait(commentRk().getCreated(), comment);
        publishAndAwait(commentRk().getCreated(), reply);
        publishAndAwait(commentRk().getCreated(), reply);

        assertThat(seeder.notifications())
                .extracting(StoredNotification::type, StoredNotification::recipientId, StoredNotification::actorId,
                        StoredNotification::commentId)
                .containsExactlyInAnyOrder(
                        tuple(NotificationType.POST_COMMENT, OWNER_ID, ACTOR_ID, commentId),
                        tuple(NotificationType.COMMENT_REPLY, ACTOR_ID, OTHER_USER_ID, replyId),
                        tuple(NotificationType.POST_COMMENT, OWNER_ID, OTHER_USER_ID, replyId));
        assertThat(seeder.notifications()).noneMatch(notification -> notification.recipientId().equals(OTHER_USER_ID));
        assertThat(seeder.processedEvents(comment.id())).isEqualTo(1);
        assertThat(seeder.processedEvents(reply.id())).isEqualTo(1);
        assertThat(seeder.row("comments", "comment_id", replyId))
                .containsEntry("reply_to", commentId)
                .containsEntry("author_id", OTHER_USER_ID)
                .containsEntry("preview", "Love this");
    }

    @Test
    void shouldUpdateTheCommentPreviewDeduplicatingByTheAmqpMessageId() {
        var commentId = UUID.randomUUID();
        seeder.seedPost(POST_ID, OWNER_ID);
        publishAndAwait(commentRk().getCreated(), PostEventMother.commentCreated(commentId, POST_ID, ACTOR_ID, null));
        var messageId = UUID.randomUUID();
        var updatedAt = NotificationIntegrationSeeder.now().plus(1, ChronoUnit.MINUTES);
        var edit = PostEventMother.commentUpdated(commentId, POST_ID, ACTOR_ID, "x".repeat(120), updatedAt);
        var sameMessageAgain = PostEventMother.commentUpdated(commentId, POST_ID, ACTOR_ID, "replayed",
                updatedAt.plusSeconds(30));

        publishCommentUpdateAndAwait(edit, messageId);
        publishCommentUpdateAndAwait(sameMessageAgain, messageId);

        assertThat(seeder.row("comments", "comment_id", commentId)).containsEntry("preview", "x".repeat(100));
        assertThat(seeder.processedEvents(messageId)).isEqualTo(1);
    }

    @Test
    void shouldRemoveTheNotificationsOfADeletedCommentAndTheReplyNotificationsOfItsReplies() {
        var commentId = UUID.randomUUID();
        var replyId = UUID.randomUUID();
        var otherCommentId = UUID.randomUUID();
        seeder.seedPost(POST_ID, OWNER_ID);
        seeder.seedComment(commentId, POST_ID, ACTOR_ID, null);
        seeder.seedComment(replyId, POST_ID, OTHER_USER_ID, commentId);
        seeder.seedComment(otherCommentId, POST_ID, OTHER_USER_ID, null);
        seeder.seedNotification(NotificationType.POST_COMMENT, OWNER_ID, ACTOR_ID,
                NotificationTarget.comment(POST_ID, commentId), true);
        seeder.seedNotification(NotificationType.COMMENT_LIKE, ACTOR_ID, OWNER_ID,
                NotificationTarget.comment(POST_ID, commentId), false);
        seeder.seedNotification(NotificationType.COMMENT_REPLY, ACTOR_ID, OTHER_USER_ID,
                NotificationTarget.reply(POST_ID, replyId, commentId), false);
        var replyPostComment = seeder.seedNotification(NotificationType.POST_COMMENT, OWNER_ID, OTHER_USER_ID,
                NotificationTarget.comment(POST_ID, replyId), false);
        var unrelated = seeder.seedNotification(NotificationType.POST_COMMENT, OWNER_ID, OTHER_USER_ID,
                NotificationTarget.comment(POST_ID, otherCommentId), false);

        publishAndAwait(commentRk().getDeleted(), PostEventMother.commentDeleted(commentId, POST_ID, ACTOR_ID));

        assertThat(seeder.notificationIds()).containsExactlyInAnyOrder(replyPostComment, unrelated);
        assertThat(seeder.row("comments", "comment_id", commentId)).containsEntry("deleted", true);
    }

    @Test
    void shouldIgnoreALateCreationOfACommentThatWasAlreadyDeleted() {
        var commentId = UUID.randomUUID();
        var repliedId = UUID.randomUUID();
        seeder.seedPost(POST_ID, OWNER_ID);
        seeder.seedComment(repliedId, POST_ID, OTHER_USER_ID, null);
        var late = PostEventMother.commentCreated(commentId, POST_ID, ACTOR_ID, repliedId);

        publishAndAwait(commentRk().getDeleted(), PostEventMother.commentDeleted(commentId, POST_ID, ACTOR_ID));
        publishAndAwait(commentRk().getCreated(), late);

        assertThat(seeder.notifications()).isEmpty();
        assertThat(seeder.row("comments", "comment_id", commentId)).containsEntry("deleted", true);
        assertThat(seeder.processedEvents(late.id())).isEqualTo(1);
    }

    @Test
    void shouldNotNotifyACommentLikeOrAReplyOnADeletedPost() {
        var commentId = UUID.randomUUID();
        seeder.seedPost(POST_ID, OWNER_ID);
        seeder.seedComment(commentId, POST_ID, OTHER_USER_ID, null);

        publishAndAwait(postRk().getDeleted(), PostEventMother.postDeleted(POST_ID, OWNER_ID));
        publishAndAwait(commentRk().getLike().getCreated(),
                PostEventMother.commentLikeCreated(POST_ID, commentId, ACTOR_ID));
        publishAndAwait(commentRk().getCreated(),
                PostEventMother.commentCreated(UUID.randomUUID(), POST_ID, ACTOR_ID, commentId));

        assertThat(seeder.notifications()).isEmpty();
    }

    @Test
    void shouldNotifyTheCommentAuthorOfACommentLikeAndRemoveItOnUnlike() {
        var commentId = UUID.randomUUID();
        seeder.seedPost(POST_ID, OWNER_ID);
        seeder.seedComment(commentId, POST_ID, OTHER_USER_ID, null);

        var like = PostEventMother.commentLikeCreated(POST_ID, commentId, ACTOR_ID);

        publishAndAwait(commentRk().getLike().getCreated(), like);
        publishAndAwait(commentRk().getLike().getCreated(), like);

        assertThat(seeder.notifications()).singleElement().satisfies(notification -> {
            assertThat(notification.type()).isEqualTo(NotificationType.COMMENT_LIKE);
            assertThat(notification.recipientId()).isEqualTo(OTHER_USER_ID);
            assertThat(notification.commentId()).isEqualTo(commentId);
            assertThat(notification.postId()).isEqualTo(POST_ID);
        });
        assertThat(seeder.processedEvents(like.id())).isEqualTo(1);

        publishAndAwait(commentRk().getLike().getDeleted(), PostEventMother.commentLikeDeleted(commentId, ACTOR_ID));

        assertThat(seeder.notifications()).isEmpty();
    }

    @Test
    void shouldNotifyThePostOwnerOfAShareAndRemoveItWhenTheShareIsDeleted() {
        seeder.seedPost(POST_ID, OWNER_ID);
        var otherShare = seeder.seedNotification(NotificationType.POST_SHARE, OWNER_ID, OTHER_USER_ID,
                NotificationTarget.post(POST_ID), false);

        var share = PostEventMother.shared(POST_ID, ACTOR_ID);

        publishAndAwait(postRk().getShare().getCreated(), share);
        publishAndAwait(postRk().getShare().getCreated(), share);

        assertThat(seeder.notifications())
                .filteredOn(notification -> notification.actorId().equals(ACTOR_ID))
                .singleElement()
                .satisfies(notification -> {
                    assertThat(notification.type()).isEqualTo(NotificationType.POST_SHARE);
                    assertThat(notification.recipientId()).isEqualTo(OWNER_ID);
                });
        assertThat(seeder.processedEvents(share.id())).isEqualTo(1);

        publishAndAwait(postRk().getShare().getDeleted(), PostEventMother.shareDeleted(POST_ID, ACTOR_ID));

        assertThat(seeder.notificationIds()).containsExactly(otherShare);
    }

    @Test
    void shouldNotifyTheOwnerOfAJoinRequestAndTheRequesterOfTheAnswer() {
        var acceptedCollab = UUID.randomUUID();
        var declinedCollab = UUID.randomUUID();
        seeder.seedCollab(acceptedCollab, OWNER_ID);
        seeder.seedCollab(declinedCollab, OWNER_ID);

        var acceptedRequest = PostEventMother.requestCreated(acceptedCollab, ACTOR_ID);
        var declinedRequest = PostEventMother.requestCreated(declinedCollab, ACTOR_ID);

        publishAndAwait(requestRk().getCreated(), acceptedRequest);
        publishAndAwait(requestRk().getCreated(), acceptedRequest);
        publishAndAwait(requestRk().getCreated(), declinedRequest);

        assertThat(seeder.notifications())
                .extracting(StoredNotification::type, StoredNotification::recipientId, StoredNotification::actorId)
                .containsOnly(tuple(NotificationType.COLLAB_REQUEST, OWNER_ID, ACTOR_ID))
                .hasSize(2);
        assertThat(seeder.processedEvents(acceptedRequest.id())).isEqualTo(1);

        var accepted = PostEventMother.requestAccepted(acceptedCollab, ACTOR_ID, OWNER_ID);
        var declined = PostEventMother.requestDeclined(declinedCollab, ACTOR_ID, OWNER_ID);
        publishAndAwait(requestRk().getAccepted(), accepted);
        publishAndAwait(requestRk().getAccepted(), accepted);
        publishAndAwait(requestRk().getDeclined(), declined);
        publishAndAwait(requestRk().getDeclined(), declined);

        assertThat(seeder.notifications())
                .extracting(StoredNotification::type, StoredNotification::recipientId, StoredNotification::actorId,
                        StoredNotification::collabId)
                .containsExactlyInAnyOrder(
                        tuple(NotificationType.COLLAB_REQUEST_ACCEPTED, ACTOR_ID, OWNER_ID, acceptedCollab),
                        tuple(NotificationType.COLLAB_REQUEST_DECLINED, ACTOR_ID, OWNER_ID, declinedCollab));
        assertThat(seeder.processedEvents(accepted.id())).isEqualTo(1);
        assertThat(seeder.processedEvents(declined.id())).isEqualTo(1);
    }

    @Test
    void shouldRemoveTheOwnersRequestNotificationWhenTheRequestIsCancelled() {
        var collabId = UUID.randomUUID();
        seeder.seedCollab(collabId, OWNER_ID);
        seeder.seedNotification(NotificationType.COLLAB_REQUEST, OWNER_ID, ACTOR_ID,
                NotificationTarget.collab(collabId), true);
        var otherRequester = seeder.seedNotification(NotificationType.COLLAB_REQUEST, OWNER_ID, OTHER_USER_ID,
                NotificationTarget.collab(collabId), false);

        publishAndAwait(requestRk().getDeleted(), PostEventMother.requestDeleted(collabId, ACTOR_ID));

        assertThat(seeder.notificationIds()).containsExactly(otherRequester);
    }

    @Test
    void shouldRemoveEveryNotificationOfADeletedPostAndNothingElse() {
        var otherPost = UUID.randomUUID();
        seeder.seedPost(POST_ID, OWNER_ID);
        seeder.seedNotification(NotificationType.POST_LIKE, OWNER_ID, ACTOR_ID, NotificationTarget.post(POST_ID), true);
        seeder.seedNotification(NotificationType.POST_COMMENT, OWNER_ID, ACTOR_ID,
                NotificationTarget.comment(POST_ID, UUID.randomUUID()), false);
        var kept = seeder.seedNotification(NotificationType.POST_LIKE, OWNER_ID, ACTOR_ID,
                NotificationTarget.post(otherPost), false);

        publishAndAwait(postRk().getDeleted(), PostEventMother.postDeleted(POST_ID, OWNER_ID));

        assertThat(seeder.notificationIds()).containsExactly(kept);
        assertThat(seeder.row("posts", "post_id", POST_ID)).containsEntry("deleted", true);
    }

    @Test
    void shouldRemoveEveryNotificationOfADeletedCollabAndIgnoreLateRequests() {
        var collabId = UUID.randomUUID();
        seeder.seedCollab(collabId, OWNER_ID);
        seeder.seedNotification(NotificationType.COLLAB_REQUEST, OWNER_ID, ACTOR_ID,
                NotificationTarget.collab(collabId), false);
        var kept = seeder.seedNotification(NotificationType.COLLAB_REQUEST, OWNER_ID, ACTOR_ID,
                NotificationTarget.collab(UUID.randomUUID()), false);

        publishAndAwait(postRk().getCollab().getDeleted(), PostEventMother.collabDeleted(collabId, OWNER_ID));
        publishAndAwait(requestRk().getCreated(), PostEventMother.requestCreated(collabId, OTHER_USER_ID));

        assertThat(seeder.notificationIds()).containsExactly(kept);
        assertThat(seeder.row("collabs", "collab_id", collabId)).containsEntry("deleted", true);
    }

    @Test
    void shouldSendAnEventMissingARequiredFieldToTheDlqWithoutSideEffects() {
        seeder.seedPost(POST_ID, OWNER_ID);
        var withoutLiker = PostLikeCreatedEvent.builder()
                .id(UUID.randomUUID()).correlationId(UUID.randomUUID()).occurredAt(NotificationIntegrationSeeder.now())
                .postId(POST_ID).source("HOME_FEED")
                .build();

        publisher.publish(exchange(), postRk().getLike().getCreated(), withoutLiker);

        awaitDlqMessages(1);
        assertThat(seeder.notifications()).isEmpty();
        assertThat(seeder.processedEvents()).isZero();
    }

    @Test
    void shouldSendAMalformedPayloadToTheDlqWithoutSideEffects() {
        publisher.publishRaw(exchange(), postRk().getLike().getCreated(), "{\"id\": \"not-a-uuid\", ",
                PostLikeCreatedEvent.class.getSimpleName(), UUID.randomUUID(), UUID.randomUUID());

        awaitDlqMessages(1);
        assertThat(seeder.notifications()).isEmpty();
        assertThat(seeder.processedEvents()).isZero();
    }

    @Test
    void shouldSendAnUnknownTypeIdToTheDlqWithoutSideEffects() {
        publisher.publishRaw(exchange(), postRk().getLike().getCreated(), "{}", "PostExplodedEvent",
                UUID.randomUUID(), UUID.randomUUID());

        awaitDlqMessages(1);
        assertThat(seeder.processedEvents()).isZero();
    }

    @Test
    void shouldSendACommentUpdateWithoutMessageIdToTheDlq() {
        var edit = PostEventMother.commentUpdated(UUID.randomUUID(), POST_ID, ACTOR_ID, "edited",
                NotificationIntegrationSeeder.now());

        publisher.publish(exchange(), commentRk().getUpdated(), edit, null, UUID.randomUUID());

        awaitDlqMessages(1);
        assertThat(seeder.count("comments")).isZero();
    }

    private void publishAndAwait(String routingKey, EventMessage event) {
        publisher.publish(exchange(), routingKey, event);
        awaitBarrier();
    }

    private void publishCommentUpdateAndAwait(CommentUpdatedEvent event, UUID messageId) {
        publisher.publish(exchange(), commentRk().getUpdated(), event, messageId, UUID.randomUUID());
        awaitBarrier();
    }

    /*
     * The queue has a single consumer that handles messages in order: once an event published after
     * the one under test is processed, the one under test was processed too (duplicates included,
     * which change nothing that could be awaited).
     */
    private void awaitBarrier() {
        var barrier = PostEventMother.postCreated(UUID.randomUUID(), UUID.randomUUID());
        publisher.publish(exchange(), postRk().getCreated(), barrier);
        await().atMost(TIMEOUT).until(() -> seeder.processedEvents(barrier.id()) == 1);
    }

    private void deliverAfter(CyclicBarrier barrier, PostLikeCreatedEvent like) {
        try {
            barrier.await();
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
        postEventsRabbitMQListener.onPostLikeCreated(like);
    }

    private void awaitDlqMessages(int expected) {
        await().atMost(TIMEOUT).until(() -> {
            var info = amqpAdmin.getQueueInfo(dlq());
            return info != null && info.getMessageCount() == expected;
        });
    }

    private String exchange() {
        return rabbitMQProperties.getExchange().getPost().getEvents();
    }

    private String dlq() {
        return rabbitMQProperties.getQueue().getPost() + ".dlq";
    }

    private RabbitMQProperties.RoutingKeys.PostKeys postRk() {
        return rabbitMQProperties.getRk().getPost();
    }

    private RabbitMQProperties.RoutingKeys.CommentKeys commentRk() {
        return rabbitMQProperties.getRk().getPost().getComment();
    }

    private RabbitMQProperties.RoutingKeys.CollabRequestKeys requestRk() {
        return rabbitMQProperties.getRk().getPost().getCollab().getRequest();
    }
}
