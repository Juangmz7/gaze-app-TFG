package com.app.notificationservice.shared.infrastructure.rabbitmq.config;

import lombok.RequiredArgsConstructor;
import org.aopalliance.aop.Advice;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarable;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.config.RetryInterceptorBuilder;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.retry.RejectAndDontRequeueRecoverer;
import org.springframework.amqp.support.converter.DefaultJacksonJavaTypeMapper;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.boot.amqp.autoconfigure.RabbitTemplateConfigurer;
import org.springframework.boot.amqp.autoconfigure.SimpleRabbitListenerContainerFactoryConfigurer;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.ImportRuntimeHints;
import org.springframework.core.retry.RetryPolicy;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.app.notificationservice.notification.infrastructure.events.CollabClosedEvent;
import com.app.notificationservice.notification.infrastructure.events.CollabDeletedEvent;
import com.app.notificationservice.notification.infrastructure.events.CollabJoinRequestAcceptedEvent;
import com.app.notificationservice.notification.infrastructure.events.CollabJoinRequestCreatedEvent;
import com.app.notificationservice.notification.infrastructure.events.CollabJoinRequestDeclinedEvent;
import com.app.notificationservice.notification.infrastructure.events.CollabJoinRequestDeletedEvent;
import com.app.notificationservice.notification.infrastructure.events.CollabOpenedEvent;
import com.app.notificationservice.notification.infrastructure.events.CommentCreatedEvent;
import com.app.notificationservice.notification.infrastructure.events.CommentDeletedEvent;
import com.app.notificationservice.notification.infrastructure.events.CommentUpdatedEvent;
import com.app.notificationservice.notification.infrastructure.events.PostCommentLikeCreatedEvent;
import com.app.notificationservice.notification.infrastructure.events.PostCommentLikeDeletedEvent;
import com.app.notificationservice.notification.infrastructure.events.PostCreatedEvent;
import com.app.notificationservice.notification.infrastructure.events.PostDeletedEvent;
import com.app.notificationservice.notification.infrastructure.events.PostLikeCreatedEvent;
import com.app.notificationservice.notification.infrastructure.events.PostLikeDeletedEvent;
import com.app.notificationservice.notification.infrastructure.events.PostShareDeletedEvent;
import com.app.notificationservice.notification.infrastructure.events.PostSharedEvent;
import com.app.notificationservice.notification.infrastructure.events.PostUpdatedEvent;
import com.app.notificationservice.notification.infrastructure.events.UserBlockedEvent;
import com.app.notificationservice.notification.infrastructure.events.UserDeletedEvent;
import com.app.notificationservice.notification.infrastructure.events.UserFollowedEvent;
import com.app.notificationservice.notification.infrastructure.events.UserRegisteredEvent;
import com.app.notificationservice.notification.infrastructure.events.UserUnblockedEvent;
import com.app.notificationservice.notification.infrastructure.events.UserUnfollowedEvent;
import com.app.notificationservice.notification.infrastructure.events.UserUpdatedEvent;

@Configuration
@EnableConfigurationProperties(RabbitMQProperties.class)
@RequiredArgsConstructor
@ImportRuntimeHints(ConsumedEventRuntimeHints.class)
public class RabbitMQConfig {

    /** Every event class the listeners consume, registered by its simple class name (the producers' __TypeId__). */
    static final List<Class<?>> CONSUMED_EVENT_TYPES = List.of(
            // q.notification-service.user.fast / .slow (social-service events)
            UserRegisteredEvent.class,
            UserUpdatedEvent.class,
            UserDeletedEvent.class,
            UserBlockedEvent.class,
            UserUnblockedEvent.class,
            UserFollowedEvent.class,
            UserUnfollowedEvent.class,
            // q.notification-service.post (post-command-service events)
            PostCreatedEvent.class,
            PostUpdatedEvent.class,
            PostDeletedEvent.class,
            PostLikeCreatedEvent.class,
            PostLikeDeletedEvent.class,
            CommentCreatedEvent.class,
            CommentUpdatedEvent.class,
            CommentDeletedEvent.class,
            PostCommentLikeCreatedEvent.class,
            PostCommentLikeDeletedEvent.class,
            PostSharedEvent.class,
            PostShareDeletedEvent.class,
            CollabOpenedEvent.class,
            CollabClosedEvent.class,
            CollabDeletedEvent.class,
            CollabJoinRequestCreatedEvent.class,
            CollabJoinRequestAcceptedEvent.class,
            CollabJoinRequestDeclinedEvent.class,
            CollabJoinRequestDeletedEvent.class
    );

    private final RabbitMQProperties props;

    /**
     * The topic exchanges this service consumes from (x.user.events, x.post.events) and publishes to
     * (x.notification.events), each with its dead-letter exchange, plus the three consumed queues with
     * their DLQs. Only routing keys with a handler are bound (an outbox event published to an unbound
     * routing key is returned as unroutable and marked PROCESSED by the OutboxRelay).
     */
    @Bean
    public Declarables notificationServiceSchema() {

        var userEventsExchangeName = props.getExchange().getUser().getEvents();
        var postEventsExchangeName = props.getExchange().getPost().getEvents();
        var notificationEventsExchangeName = props.getExchange().getNotification().getEvents();

        var userFastQueueName = props.getQueue().getUser().getFast();
        var userSlowQueueName = props.getQueue().getUser().getSlow();
        var postQueueName = props.getQueue().getPost();

        var userEventsExchange = new TopicExchange(userEventsExchangeName);
        var userEventsDlx = new DirectExchange(deadLetterExchangeName(userEventsExchangeName));

        var postEventsExchange = new TopicExchange(postEventsExchangeName);
        var postEventsDlx = new DirectExchange(deadLetterExchangeName(postEventsExchangeName));

        var notificationEventsExchange = new TopicExchange(notificationEventsExchangeName);
        var notificationEventsDlx = new DirectExchange(deadLetterExchangeName(notificationEventsExchangeName));

        Queue userFastQueue = buildQueue(userFastQueueName, userEventsExchangeName);
        Queue userFastDlq = buildDlq(userFastQueueName);

        Queue userSlowQueue = buildQueue(userSlowQueueName, userEventsExchangeName);
        Queue userSlowDlq = buildDlq(userSlowQueueName);

        Queue postQueue = buildQueue(postQueueName, postEventsExchangeName);
        Queue postDlq = buildDlq(postQueueName);

        var declarables = new ArrayList<Declarable>(List.of(
                userEventsExchange,
                userEventsDlx,
                postEventsExchange,
                postEventsDlx,
                notificationEventsExchange,
                notificationEventsDlx,

                userFastQueue,
                userFastDlq,
                userSlowQueue,
                userSlowDlq,
                postQueue,
                postDlq,

                // --- DLQ bindings: one per queue, keyed off the queue name (not any single rk) ---
                BindingBuilder
                        .bind(userFastDlq)
                        .to(userEventsDlx)
                        .with(deadLetterRoutingKey(userFastQueueName)),

                BindingBuilder
                        .bind(userSlowDlq)
                        .to(userEventsDlx)
                        .with(deadLetterRoutingKey(userSlowQueueName)),

                BindingBuilder
                        .bind(postDlq)
                        .to(postEventsDlx)
                        .with(deadLetterRoutingKey(postQueueName))
        ));

        declarables.addAll(bindings(userFastQueue, userEventsExchange, userFastRoutingKeys()));
        declarables.addAll(bindings(userSlowQueue, userEventsExchange, userSlowRoutingKeys()));
        declarables.addAll(bindings(postQueue, postEventsExchange, postRoutingKeys()));

        return new Declarables(declarables);
    }

    // --- user.fast queue: creations and updates ---
    List<String> userFastRoutingKeys() {
        var user = props.getRk().getUser();
        return List.of(
                user.getRegistered(),
                user.getUpdated(),
                user.getBlock().getCreated(),
                user.getFollow().getCreated()
        );
    }

    // --- user.slow queue: deletions ---
    List<String> userSlowRoutingKeys() {
        var user = props.getRk().getUser();
        return List.of(
                user.getDeleted(),
                user.getBlock().getDeleted(),
                user.getFollow().getDeleted()
        );
    }

    // --- post queue: every post event in one queue, so a post is projected before its likes/comments ---
    List<String> postRoutingKeys() {
        var post = props.getRk().getPost();
        var comment = post.getComment();
        var collab = post.getCollab();
        return List.of(
                post.getCreated(),
                post.getUpdated(),
                post.getDeleted(),
                post.getLike().getCreated(),
                post.getLike().getDeleted(),
                comment.getCreated(),
                comment.getUpdated(),
                comment.getDeleted(),
                comment.getLike().getCreated(),
                comment.getLike().getDeleted(),
                post.getShare().getCreated(),
                post.getShare().getDeleted(),
                collab.getOpened().getPostCreated(),
                collab.getOpened().getExistingPost(),
                collab.getClosed(),
                collab.getDeleted(),
                collab.getRequest().getCreated(),
                collab.getRequest().getAccepted(),
                collab.getRequest().getDeclined(),
                collab.getRequest().getDeleted()
        );
    }

    private static List<Binding> bindings(Queue queue, TopicExchange exchange, List<String> routingKeys) {
        return routingKeys.stream()
                .map(routingKey -> BindingBuilder.bind(queue).to(exchange).with(routingKey))
                .toList();
    }

    Queue buildQueue(String queueName, String exchangeName) {
        return QueueBuilder
                .durable(queueName)
                .withArgument("x-dead-letter-exchange", deadLetterExchangeName(exchangeName))
                .withArgument("x-dead-letter-routing-key", deadLetterRoutingKey(queueName))
                .build();
    }

    Queue buildDlq(String queueName) {
        return QueueBuilder
                .durable(queueName + ".dlq")
                .build();
    }

    String deadLetterExchangeName(String exchangeName) {
        return exchangeName + ".dlx";
    }

    String deadLetterRoutingKey(String key) {
        return key + ".fall-back";
    }

    @Bean
    public SimpleRabbitListenerContainerFactory rabbitListenerContainerFactory(
            ConnectionFactory connectionFactory,
            SimpleRabbitListenerContainerFactoryConfigurer configurer) {

        SimpleRabbitListenerContainerFactory factory = new SimpleRabbitListenerContainerFactory();

        configurer.configure(factory, connectionFactory);

        /*
         * Continue the producer's trace: the listener observation extracts the W3C
         * "traceparent"/"baggage" headers and opens a consumer span around the delivery.
         * The observation wraps the whole advice chain, so every retry attempt made by
         * retryInterceptor() runs inside that same span (and therefore the same trace).
         * Spring Boot defaults spring.rabbitmq.listener.simple.observation-enabled to
         * false, so it is forced on here, after configurer.configure(...) applied it.
         */
        factory.setObservationEnabled(true);
        factory.setDefaultRequeueRejected(false);
        factory.setAdviceChain(retryInterceptor());

        return factory;
    }

    @Bean
    public Advice retryInterceptor() {
        RetryPolicy retryPolicy = RetryPolicy.builder()
                .maxRetries(2)
                /*
                 * Backoff:
                 * 2s, then 4s, then up to max 100s.
                 */
                .delay(Duration.ofMillis(2000))
                .multiplier(2.0)
                .maxDelay(Duration.ofMillis(100000))

                /*
                 * These exceptions are not retried.
                 *
                 * They go directly to the recoverer.
                 * RejectAndDontRequeueRecoverer rejects the message with requeue=false.
                 * If the queue has DLX configured, RabbitMQ sends it to the DLQ.
                 */
                .excludes(
                        AmqpRejectAndDontRequeueException.class,
                        IllegalArgumentException.class
                )
                .build();

        return RetryInterceptorBuilder.stateless()
                .retryPolicy(retryPolicy)
                .recoverer(new RejectAndDontRequeueRecoverer())
                .build();
    }

    @Bean
    public MessageConverter messageConverter() {
        var converter = new JacksonJsonMessageConverter();

        /*
         * Class-level @RabbitListener beans pick a @RabbitHandler from the __TypeId__ header.
         * The producers' outbox relays (post-command-service, social-service) set it to the
         * event's simple class name, so map those logical ids to this service's own classes.
         */
        var typeMapper = new DefaultJacksonJavaTypeMapper();
        typeMapper.setTrustedPackages("*");
        typeMapper.setIdClassMapping(typeIds(CONSUMED_EVENT_TYPES));
        converter.setJavaTypeMapper(typeMapper);

        return converter;
    }

    private static Map<String, Class<?>> typeIds(List<Class<?>> types) {
        return types.stream().collect(Collectors.toMap(Class::getSimpleName, Function.identity()));
    }

    @Bean
    public RabbitTemplate rabbitTemplate(
            RabbitTemplateConfigurer configurer,
            MessageConverter messageConverter,
            CachingConnectionFactory cachingConnectionFactory) {

        var template = new RabbitTemplate();

        // Apply spring.rabbitmq.template.* the same way Boot's own RabbitTemplate bean does.
        configurer.configure(template, cachingConnectionFactory);
        template.setMessageConverter(messageConverter);
        // Unroutable messages are returned to the publisher instead of silently dropped
        // (requires spring.rabbitmq.publisher-returns). Used by the outbox relay.
        template.setMandatory(true);

        /*
         * Publish the current trace context as W3C string headers ("traceparent", plus
         * "baggage" when present) so the Go (Watermill: string-only headers) and Python
         * (FastStream) consumers can continue the trace. Spring Boot defaults
         * spring.rabbitmq.template.observation-enabled to false.
         */
        template.setObservationEnabled(true);

        return template;
    }
}
