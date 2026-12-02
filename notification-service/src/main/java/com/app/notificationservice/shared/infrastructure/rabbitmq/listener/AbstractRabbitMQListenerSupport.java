package com.app.notificationservice.shared.infrastructure.rabbitmq.listener;

import java.time.Instant;
import java.util.UUID;

import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;

import com.app.notificationservice.shared.infrastructure.events.EventMessage;
import com.app.notificationservice.shared.infrastructure.rabbitmq.config.RabbitMQProperties;
import com.app.notificationservice.shared.infrastructure.repository.ProcessedEventsRepository;

/**
 * Base class of the class-level {@code @RabbitListener} beans: idempotency through
 * {@code processed_events} and the envelope checks every consumed event needs. Event-specific
 * validation lives in each listener, next to the event it checks.
 */
@Slf4j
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

    /** {@link #isEventAlreadyProcessed}, logging the skipped duplicate at WARN. */
    protected final boolean isDuplicateEvent(UUID eventId, UUID correlationId) {
        if (isEventAlreadyProcessed(eventId, correlationId)) {
            log.warn("Detected duplicate event {} with correlationId {}, skipping", eventId, correlationId);
            return true;
        }
        return false;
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

    protected final void validateEventEnvelope(EventMessage event) {
        validateEventEnvelope(
                event,
                event != null ? event.id() : null,
                event != null ? event.correlationId() : null,
                event != null ? event.occurredAt() : null
        );
    }

    /** Fails with IllegalArgumentException (straight to the DLQ) when a required event field is missing. */
    protected final void requireField(Object value, String fieldName) {
        if (value == null) {
            throw new IllegalArgumentException(String.format("event.%s must not be null", fieldName));
        }
    }

    /** Like {@link #requireField}, also rejecting blank text. */
    protected final void requireText(String value, String fieldName) {
        requireField(value, fieldName);
        if (value.isBlank()) {
            throw new IllegalArgumentException(String.format("event.%s must not be blank", fieldName));
        }
    }

    /** Fails with IllegalArgumentException when both users of a relationship event are the same. */
    protected final void requireDistinctUsers(Object userId, Object otherUserId, String relationship) {
        if (userId.equals(otherUserId)) {
            throw new IllegalArgumentException(String.format("event %s users must be different", relationship));
        }
    }

}
