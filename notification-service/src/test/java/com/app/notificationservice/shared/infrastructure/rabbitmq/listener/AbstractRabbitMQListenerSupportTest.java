package com.app.notificationservice.shared.infrastructure.rabbitmq.listener;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;

import com.app.notificationservice.shared.infrastructure.rabbitmq.config.RabbitMQProperties;
import com.app.notificationservice.shared.infrastructure.repository.ProcessedEventsRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AbstractRabbitMQListenerSupportTest {

    private static final String EVENT_TYPE = "PostLikeCreatedEvent";

    @Mock
    private ProcessedEventsRepository processedEventsRepository;

    @Test
    void shouldReportAnEventAsProcessedWhenItsIdIsStored() {
        var eventId = UUID.randomUUID();
        when(processedEventsRepository.existsById(eventId)).thenReturn(true);

        assertThat(listener().alreadyProcessed(eventId, UUID.randomUUID())).isTrue();
    }

    @Test
    void shouldRecordTheProcessedEventIdempotently() {
        var eventId = UUID.randomUUID();
        var correlationId = UUID.randomUUID();

        listener().markProcessed(eventId, correlationId, EVENT_TYPE);

        verify(processedEventsRepository).insertIfAbsent(eventId, correlationId, EVENT_TYPE);
    }

    @Test
    void shouldWrapTheCauseSoTheMessageIsRejectedWithoutRequeue() {
        var cause = new IllegalArgumentException("Unsupported post event payload");

        var rejection = listener().reject(cause);

        assertThat(rejection).isInstanceOf(AmqpRejectAndDontRequeueException.class).hasCause(cause);
        assertThat(rejection.getMessage()).contains("Unsupported post event payload");
    }

    @Test
    void shouldAcceptACompleteEnvelope() {
        assertThatNoException().isThrownBy(() ->
                listener().validate(new Object(), UUID.randomUUID(), UUID.randomUUID(), Instant.now()));
    }

    @Test
    void shouldRejectAnIncompleteEnvelopeWithANonRetryableException() {
        var listener = listener();

        assertThatThrownBy(() -> listener.validate(null, UUID.randomUUID(), UUID.randomUUID(), Instant.now()))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("event must not be null");
        assertThatThrownBy(() -> listener.validate(new Object(), null, UUID.randomUUID(), Instant.now()))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("event.id must not be null");
        assertThatThrownBy(() -> listener.validate(new Object(), UUID.randomUUID(), null, Instant.now()))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("event.correlationId must not be null");
        assertThatThrownBy(() -> listener.validate(new Object(), UUID.randomUUID(), UUID.randomUUID(), null))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("event.occurredAt must not be null");
    }

    @Test
    void shouldRejectAMissingRequiredFieldWithANonRetryableException() {
        var listener = listener();

        assertThatNoException().isThrownBy(() -> listener.require(UUID.randomUUID(), "postId"));
        assertThatThrownBy(() -> listener.require(null, "postId"))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("event.postId must not be null");
    }

    @Test
    void shouldRejectMissingOrBlankText() {
        var listener = listener();

        assertThatNoException().isThrownBy(() -> listener.requireNonBlank("alice", "username"));
        assertThatThrownBy(() -> listener.requireNonBlank(null, "username"))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("event.username must not be null");
        assertThatThrownBy(() -> listener.requireNonBlank("  ", "username"))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("event.username must not be blank");
    }

    @Test
    void shouldRejectARelationshipOfAUserWithThemselves() {
        var listener = listener();
        var userId = UUID.randomUUID();

        assertThatNoException().isThrownBy(() -> listener.distinct(userId, UUID.randomUUID(), "follow"));
        assertThatThrownBy(() -> listener.distinct(userId, userId, "follow"))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("event follow users must be different");
    }

    private TestListener listener() {
        return new TestListener(processedEventsRepository);
    }

    private static final class TestListener extends AbstractRabbitMQListenerSupport {

        private TestListener(ProcessedEventsRepository processedEventsRepository) {
            super(processedEventsRepository, new RabbitMQProperties());
        }

        boolean alreadyProcessed(UUID eventId, UUID correlationId) {
            return isEventAlreadyProcessed(eventId, correlationId);
        }

        void markProcessed(UUID eventId, UUID correlationId, String eventType) {
            setEventAsProcessed(eventId, correlationId, eventType);
        }

        AmqpRejectAndDontRequeueException reject(RuntimeException exception) {
            return rejectToDlq(exception);
        }

        void validate(Object event, UUID eventId, UUID correlationId, Instant occurredAt) {
            validateEventEnvelope(event, eventId, correlationId, occurredAt);
        }

        void require(Object value, String fieldName) {
            requireField(value, fieldName);
        }

        void requireNonBlank(String value, String fieldName) {
            requireText(value, fieldName);
        }

        void distinct(Object userId, Object otherUserId, String relationship) {
            requireDistinctUsers(userId, otherUserId, relationship);
        }
    }
}
