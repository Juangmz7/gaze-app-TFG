package com.app.notificationservice.shared.testutil;

import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.UUID;

import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.converter.DefaultJacksonJavaTypeMapper;

import com.app.notificationservice.shared.infrastructure.events.EventMessage;
import com.app.notificationservice.shared.infrastructure.mapper.JsonMapper;

/**
 * Publishes events the way the producers' OutboxRelay does: raw JSON, message id = outbox id,
 * correlation id, and the simple class name as __TypeId__.
 */
public final class TestEventPublisher {

    private final RabbitTemplate rabbitTemplate;
    private final JsonMapper jsonMapper;

    public TestEventPublisher(RabbitTemplate rabbitTemplate, JsonMapper jsonMapper) {
        this.rabbitTemplate = Objects.requireNonNull(rabbitTemplate);
        this.jsonMapper = Objects.requireNonNull(jsonMapper);
    }

    public void publish(String exchange, String routingKey, EventMessage event) {
        publish(exchange, routingKey, event, event.id(), event.correlationId());
    }

    public void publish(String exchange, String routingKey, Object payload, UUID messageId, UUID correlationId) {
        publishRaw(exchange, routingKey, jsonMapper.toJson(payload), payload.getClass().getSimpleName(), messageId,
                correlationId);
    }

    public void publishRaw(
            String exchange, String routingKey, String json, String typeId, UUID messageId, UUID correlationId) {
        var builder = MessageBuilder
                .withBody(Objects.requireNonNull(json).getBytes(StandardCharsets.UTF_8))
                .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                .setHeader(DefaultJacksonJavaTypeMapper.DEFAULT_CLASSID_FIELD_NAME, Objects.requireNonNull(typeId));
        if (messageId != null) {
            builder.setMessageId(messageId.toString());
        }
        if (correlationId != null) {
            builder.setCorrelationId(correlationId.toString());
        }
        rabbitTemplate.send(Objects.requireNonNull(exchange), Objects.requireNonNull(routingKey), builder.build());
    }
}
