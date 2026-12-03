package com.app.notificationservice.shared.infrastructure.rabbitmq.config;

import lombok.RequiredArgsConstructor;
import org.aopalliance.aop.Advice;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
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
import org.springframework.core.retry.RetryPolicy;

import java.time.Duration;
import java.util.Arrays;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Configuration
@EnableConfigurationProperties(RabbitMQProperties.class)
@RequiredArgsConstructor
public class RabbitMQConfig {

    private final RabbitMQProperties props;

    /*
     * Only the exchanges for now: the topic exchanges this service consumes from (x.user.events,
     * x.post.events) and publishes to (x.notification.events), each with its dead-letter exchange.
     * Queues, their DLQs and bindings are added with the listeners that consume them, through
     * buildQueue/buildDlq (an outbox event published to an unbound routing key is returned as
     * unroutable and marked PROCESSED by the OutboxRelay).
     */
    @Bean
    public Declarables notificationServiceSchema() {

        var userEventsExchangeName = props.getExchange().getUser().getEvents();
        var postEventsExchangeName = props.getExchange().getPost().getEvents();
        var notificationEventsExchangeName = props.getExchange().getNotification().getEvents();

        var userEventsExchange = new TopicExchange(userEventsExchangeName);
        var userEventsDlx = new DirectExchange(deadLetterExchangeName(userEventsExchangeName));

        var postEventsExchange = new TopicExchange(postEventsExchangeName);
        var postEventsDlx = new DirectExchange(deadLetterExchangeName(postEventsExchangeName));

        var notificationEventsExchange = new TopicExchange(notificationEventsExchangeName);
        var notificationEventsDlx = new DirectExchange(deadLetterExchangeName(notificationEventsExchangeName));

        return new Declarables(
                userEventsExchange,
                userEventsDlx,
                postEventsExchange,
                postEventsDlx,
                notificationEventsExchange,
                notificationEventsDlx
        );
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
         * Empty until the first listener is added: each consumed event class goes in here.
         */
        var typeMapper = new DefaultJacksonJavaTypeMapper();
        typeMapper.setTrustedPackages("*");
        typeMapper.setIdClassMapping(typeIds());
        converter.setJavaTypeMapper(typeMapper);

        return converter;
    }

    private static Map<String, Class<?>> typeIds(Class<?>... types) {
        return Arrays.stream(types).collect(Collectors.toMap(Class::getSimpleName, Function.identity()));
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
