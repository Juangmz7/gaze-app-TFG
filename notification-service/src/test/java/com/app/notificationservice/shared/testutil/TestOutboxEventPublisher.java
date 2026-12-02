package com.app.notificationservice.shared.testutil;

import java.util.Objects;

import com.app.notificationservice.shared.infrastructure.entity.OutboxEvent;
import com.app.notificationservice.shared.infrastructure.outbox.OutboxDestination;
import com.app.notificationservice.shared.infrastructure.rabbitmq.config.RabbitMQProperties;
import com.app.notificationservice.shared.infrastructure.rabbitmq.publisher.EventPublisher;

/** {@link EventPublisher} of {@link TestOutboxEvent}, shaped like a real outbound event publisher. */
public class TestOutboxEventPublisher implements EventPublisher {

    public static final String ROUTING_KEY = "rk.notification.test";

    private final RabbitMQProperties properties;

    public TestOutboxEventPublisher(RabbitMQProperties properties) {
        this.properties = Objects.requireNonNull(properties, "properties must not be null");
    }

    @Override
    public boolean supports(String eventType) {
        return TestOutboxEvent.class.getSimpleName().equals(eventType);
    }

    @Override
    public OutboxDestination destination(OutboxEvent outboxEvent) {
        return new OutboxDestination(properties.getExchange().getNotification().getEvents(), ROUTING_KEY);
    }
}
