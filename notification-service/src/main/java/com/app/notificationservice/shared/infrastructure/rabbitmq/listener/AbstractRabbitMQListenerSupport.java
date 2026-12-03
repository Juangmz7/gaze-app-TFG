package com.app.notificationservice.shared.infrastructure.rabbitmq.listener;

import java.time.Instant;
import java.util.UUID;

import org.springframework.amqp.AmqpRejectAndDontRequeueException;

import com.app.notificationservice.shared.infrastructure.rabbitmq.config.RabbitMQProperties;
import com.app.notificationservice.shared.infrastructure.repository.ProcessedEventsRepository;

/**
 * Base class of the class-level {@code @RabbitListener} beans: idempotency through
 * {@code processed_events} and the envelope checks every consumed event needs. Event-specific
 * validation lives in each listener, next to the event it checks.
 */
public abstract class AbstractRabbitMQListenerSupport {

    private final ProcessedEventsRepository processedEventsRepository;
    protected final RabbitMQProperties rabbitMQProperties;

    protected AbstractRabbitMQListenerSupport(
            ProcessedEventsRepository processedEventsRepository,
            RabbitMQProperties rabbitMQProperties) {
        this.processedEventsRepository = processedEventsRepository;
        this.rabbitMQProperties = rabbitMQProperties;
    }

    protected final boolean isEventAlreadyProcessed(UUID eventId, UUID correlationId) {
        return processedEventsRepository.existsById(eventId);
    }

    protected final void setEventAsProcessed(UUID eventId, UUID correlationId, String eventType) {
        processedEventsRepository.insertIfAbsent(eventId, correlationId, eventType);
    }

    protected final AmqpRejectAndDontRequeueException rejectToDlq(RuntimeException exception) {
        return new AmqpRejectAndDontRequeueException(exception.getMessage(), exception);
    }

    /** Fails with IllegalArgumentException (not retried: straight to the DLQ) on an incomplete envelope. */
    protected final void validateEventEnvelope(Object event, UUID eventId, UUID correlationId, Instant occurredAt) {
        if (event == null) {
            throw new IllegalArgumentException("event must not be null");
        }
        if (eventId == null) {
            throw new IllegalArgumentException("event.id must not be null");
        }
        if (correlationId == null) {
            throw new IllegalArgumentException("event.correlationId must not be null");
        }
        if (occurredAt == null) {
            throw new IllegalArgumentException("event.occurredAt must not be null");
        }
    }

}
