package com.app.notificationservice.shared.testutil;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

import com.app.notificationservice.shared.infrastructure.rabbitmq.config.RabbitMQProperties;

/**
 * Outbox test fixtures: the publisher of {@link TestOutboxEvent} and a test-only queue bound to
 * its routing key on {@code x.notification.events}, so a test can read what the relay published.
 */
@TestConfiguration(proxyBeanMethods = false)
public class OutboxTestConfiguration {

    public static final String TEST_QUEUE = "q.notification-service.test.outbox";

    @Bean
    TestOutboxEventPublisher testOutboxEventPublisher(RabbitMQProperties properties) {
        return new TestOutboxEventPublisher(properties);
    }

    @Bean
    Queue testOutboxQueue() {
        return QueueBuilder.durable(TEST_QUEUE).build();
    }

    @Bean
    Binding testOutboxBinding(Queue testOutboxQueue, RabbitMQProperties properties) {
        return BindingBuilder
                .bind(testOutboxQueue)
                .to(new TopicExchange(properties.getExchange().getNotification().getEvents()))
                .with(TestOutboxEventPublisher.ROUTING_KEY);
    }
}
