package com.app.notificationservice.shared.infrastructure.rabbitmq.config;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Declarable;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Exchange;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.support.converter.DefaultJacksonJavaTypeMapper;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;

import com.app.notificationservice.notification.infrastructure.events.CommentUpdatedEvent;
import com.app.notificationservice.notification.infrastructure.events.PostLikeCreatedEvent;
import com.app.notificationservice.notification.infrastructure.events.UserFollowedEvent;

import static org.assertj.core.api.Assertions.assertThat;

class RabbitMQConfigTest {

    private static final String USER_FAST = "q.notification-service.user.fast";
    private static final String USER_SLOW = "q.notification-service.user.slow";
    private static final String POST = "q.notification-service.post";

    private final RabbitMQConfig config = new RabbitMQConfig(properties());

    @Test
    void shouldDeclareThePropertyDrivenTopicExchangesWithTheirDeadLetterExchanges() {
        Map<String, Exchange> exchanges = declarables().stream()
                .filter(Exchange.class::isInstance)
                .map(Exchange.class::cast)
                .collect(Collectors.toMap(Exchange::getName, exchange -> exchange));

        assertThat(exchanges).containsOnlyKeys(
                "x.user.events", "x.user.events.dlx",
                "x.post.events", "x.post.events.dlx",
                "x.notification.events", "x.notification.events.dlx");
        assertThat(exchanges.get("x.user.events")).isInstanceOf(TopicExchange.class);
        assertThat(exchanges.get("x.post.events")).isInstanceOf(TopicExchange.class);
        assertThat(exchanges.get("x.notification.events")).isInstanceOf(TopicExchange.class);
        assertThat(exchanges.get("x.notification.events.dlx")).isInstanceOf(DirectExchange.class);
        assertThat(exchanges.values()).allSatisfy(exchange -> assertThat(exchange.isDurable()).isTrue());
    }

    @Test
    void shouldDeclareTheThreeConsumedQueuesWithTheirDeadLetterQueues() {
        Map<String, Queue> queues = declarables().stream()
                .filter(Queue.class::isInstance)
                .map(Queue.class::cast)
                .collect(Collectors.toMap(Queue::getName, queue -> queue));

        assertThat(queues).containsOnlyKeys(
                USER_FAST, USER_FAST + ".dlq", USER_SLOW, USER_SLOW + ".dlq", POST, POST + ".dlq");
        assertThat(queues.get(USER_FAST).getArguments())
                .containsEntry("x-dead-letter-exchange", "x.user.events.dlx")
                .containsEntry("x-dead-letter-routing-key", USER_FAST + ".fall-back");
        assertThat(queues.get(POST).getArguments())
                .containsEntry("x-dead-letter-exchange", "x.post.events.dlx")
                .containsEntry("x-dead-letter-routing-key", POST + ".fall-back");
        assertThat(queues.values()).allSatisfy(queue -> assertThat(queue.isDurable()).isTrue());
    }

    @Test
    void shouldBindEachQueueToExactlyItsRoutingKeys() {
        assertThat(routingKeysBoundTo(USER_FAST, "x.user.events")).containsExactlyInAnyOrder(
                "rk.user.registered", "rk.user.updated", "rk.user.block.created", "rk.user.follow.created");
        assertThat(routingKeysBoundTo(USER_SLOW, "x.user.events")).containsExactlyInAnyOrder(
                "rk.user.deleted", "rk.user.block.deleted", "rk.user.follow.deleted");
        assertThat(routingKeysBoundTo(POST, "x.post.events")).containsExactlyInAnyOrder(
                "rk.post.created", "rk.post.updated", "rk.post.deleted",
                "rk.post.like.created", "rk.post.like.deleted",
                "rk.post.comment.created", "rk.post.comment.updated", "rk.post.comment.deleted",
                "rk.post.comment.like.created", "rk.post.comment.like.deleted",
                "rk.post.share.created", "rk.post.share.deleted",
                "rk.post.collab.opened.post-created", "rk.post.collab.opened.existing-post",
                "rk.post.collab.closed", "rk.post.collab.deleted",
                "rk.post.collab.request.created", "rk.post.collab.request.accepted",
                "rk.post.collab.request.declined", "rk.post.collab.request.deleted");
    }

    @Test
    void shouldBindEachDeadLetterQueueToItsQueueFallBackKey() {
        assertThat(routingKeysBoundTo(USER_FAST + ".dlq", "x.user.events.dlx"))
                .containsExactly(USER_FAST + ".fall-back");
        assertThat(routingKeysBoundTo(USER_SLOW + ".dlq", "x.user.events.dlx"))
                .containsExactly(USER_SLOW + ".fall-back");
        assertThat(routingKeysBoundTo(POST + ".dlq", "x.post.events.dlx")).containsExactly(POST + ".fall-back");
    }

    @Test
    void shouldBuildDurableQueuesThatDeadLetterToTheExchangeDlxWithTheQueueFallBackKey() {
        var queue = config.buildQueue("q.notification-service.post", "x.post.events");
        var dlq = config.buildDlq("q.notification-service.post");

        assertThat(queue.isDurable()).isTrue();
        assertThat(queue.getArguments())
                .containsEntry("x-dead-letter-exchange", "x.post.events.dlx")
                .containsEntry("x-dead-letter-routing-key", "q.notification-service.post.fall-back");
        assertThat(dlq.getName()).isEqualTo("q.notification-service.post.dlq");
        assertThat(dlq.isDurable()).isTrue();
    }

    @Test
    void shouldConvertMessagesWithJackson() {
        assertThat(config.messageConverter()).isInstanceOf(JacksonJsonMessageConverter.class);
    }

    @Test
    void shouldResolveTheProducersSimpleClassNameTypeIdsToTheConsumerClasses() {
        var converter = (JacksonJsonMessageConverter) config.messageConverter();
        var typeMapper = (DefaultJacksonJavaTypeMapper) converter.getJavaTypeMapper();

        assertThat(typeMapper.toJavaType(typeId("PostLikeCreatedEvent")).getRawClass())
                .isEqualTo(PostLikeCreatedEvent.class);
        assertThat(typeMapper.toJavaType(typeId("UserFollowedEvent")).getRawClass())
                .isEqualTo(UserFollowedEvent.class);
        assertThat(typeMapper.toJavaType(typeId("CommentUpdatedEvent")).getRawClass())
                .isEqualTo(CommentUpdatedEvent.class);
    }

    @Test
    void shouldRegisterTwentySixConsumedEventsWithUniqueSimpleNames() {
        assertThat(RabbitMQConfig.CONSUMED_EVENT_TYPES).hasSize(26);
        assertThat(RabbitMQConfig.CONSUMED_EVENT_TYPES.stream().map(Class::getSimpleName).distinct()).hasSize(26);
    }

    private List<Declarable> declarables() {
        return List.copyOf(config.notificationServiceSchema().getDeclarables());
    }

    private List<String> routingKeysBoundTo(String queueName, String exchangeName) {
        return declarables().stream()
                .filter(Binding.class::isInstance)
                .map(Binding.class::cast)
                .filter(binding -> binding.getDestination().equals(queueName)
                        && binding.getExchange().equals(exchangeName))
                .map(Binding::getRoutingKey)
                .toList();
    }

    private static MessageProperties typeId(String typeId) {
        var properties = new MessageProperties();
        properties.setHeader(DefaultJacksonJavaTypeMapper.DEFAULT_CLASSID_FIELD_NAME, typeId);
        return properties;
    }

    private static RabbitMQProperties properties() {
        var properties = new RabbitMQProperties();
        properties.getExchange().getUser().setEvents("x.user.events");
        properties.getExchange().getPost().setEvents("x.post.events");
        properties.getExchange().getNotification().setEvents("x.notification.events");

        properties.getQueue().getUser().setFast(USER_FAST);
        properties.getQueue().getUser().setSlow(USER_SLOW);
        properties.getQueue().setPost(POST);

        var user = properties.getRk().getUser();
        user.setRegistered("rk.user.registered");
        user.setUpdated("rk.user.updated");
        user.setDeleted("rk.user.deleted");
        user.getFollow().setCreated("rk.user.follow.created");
        user.getFollow().setDeleted("rk.user.follow.deleted");
        user.getBlock().setCreated("rk.user.block.created");
        user.getBlock().setDeleted("rk.user.block.deleted");

        var post = properties.getRk().getPost();
        post.setCreated("rk.post.created");
        post.setUpdated("rk.post.updated");
        post.setDeleted("rk.post.deleted");
        post.getLike().setCreated("rk.post.like.created");
        post.getLike().setDeleted("rk.post.like.deleted");
        post.getShare().setCreated("rk.post.share.created");
        post.getShare().setDeleted("rk.post.share.deleted");
        post.getComment().setCreated("rk.post.comment.created");
        post.getComment().setUpdated("rk.post.comment.updated");
        post.getComment().setDeleted("rk.post.comment.deleted");
        post.getComment().getLike().setCreated("rk.post.comment.like.created");
        post.getComment().getLike().setDeleted("rk.post.comment.like.deleted");
        post.getCollab().getOpened().setPostCreated("rk.post.collab.opened.post-created");
        post.getCollab().getOpened().setExistingPost("rk.post.collab.opened.existing-post");
        post.getCollab().setClosed("rk.post.collab.closed");
        post.getCollab().setDeleted("rk.post.collab.deleted");
        post.getCollab().getRequest().setCreated("rk.post.collab.request.created");
        post.getCollab().getRequest().setAccepted("rk.post.collab.request.accepted");
        post.getCollab().getRequest().setDeclined("rk.post.collab.request.declined");
        post.getCollab().getRequest().setDeleted("rk.post.collab.request.deleted");
        return properties;
    }
}
