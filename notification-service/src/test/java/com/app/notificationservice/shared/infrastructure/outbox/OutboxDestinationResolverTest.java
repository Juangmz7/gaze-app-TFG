package com.app.notificationservice.shared.infrastructure.outbox;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.app.notificationservice.shared.infrastructure.entity.OutboxEvent;
import com.app.notificationservice.shared.infrastructure.enums.EventStatus;
import com.app.notificationservice.shared.infrastructure.exceptions.EventPublisherNotFound;
import com.app.notificationservice.shared.infrastructure.rabbitmq.publisher.EventPublisher;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OutboxDestinationResolverTest {

    private static final String EXCHANGE = "x.notification.events";

    @Test
    void shouldAssignExchangeAndRoutingKeyFromThePublisherThatSupportsTheEventType() {
        var resolver = new OutboxDestinationResolver(List.of(
                publisher("OtherEvent", "rk.notification.other"),
                publisher("NotificationCreatedEvent", "rk.notification.created")));
        var outboxEvent = pendingRow("NotificationCreatedEvent");

        resolver.assignDestination(outboxEvent);

        assertThat(outboxEvent.getExchange()).isEqualTo(EXCHANGE);
        assertThat(outboxEvent.getRoutingKey()).isEqualTo("rk.notification.created");
    }

    @Test
    void shouldFailTheInsertWhenNoPublisherSupportsTheEventType() {
        var resolver = new OutboxDestinationResolver(List.of(publisher("OtherEvent", "rk.notification.other")));
        var outboxEvent = pendingRow("NotificationCreatedEvent");

        assertThatThrownBy(() -> resolver.assignDestination(outboxEvent))
                .isInstanceOf(EventPublisherNotFound.class)
                .hasMessage("No publisher for: NotificationCreatedEvent");
        assertThat(outboxEvent.getExchange()).isNull();
        assertThat(outboxEvent.getRoutingKey()).isNull();
    }

    @Test
    void shouldFailTheInsertWhenTheServiceHasNoPublisherAtAll() {
        var resolver = new OutboxDestinationResolver(List.of());

        assertThatThrownBy(() -> resolver.assignDestination(pendingRow("NotificationCreatedEvent")))
                .isInstanceOf(EventPublisherNotFound.class);
    }

    @Test
    void shouldKeepADestinationThatIsAlreadySet() {
        var resolver = new OutboxDestinationResolver(List.of());
        var outboxEvent = pendingRow("NotificationCreatedEvent");
        outboxEvent.setExchange("x.preset");
        outboxEvent.setRoutingKey("rk.preset");

        resolver.assignDestination(outboxEvent);

        assertThat(outboxEvent.getExchange()).isEqualTo("x.preset");
        assertThat(outboxEvent.getRoutingKey()).isEqualTo("rk.preset");
    }

    private static EventPublisher publisher(String eventType, String routingKey) {
        return new EventPublisher() {
            @Override
            public boolean supports(String type) {
                return eventType.equals(type);
            }

            @Override
            public OutboxDestination destination(OutboxEvent outboxEvent) {
                return new OutboxDestination(EXCHANGE, routingKey);
            }
        };
    }

    private static OutboxEvent pendingRow(String eventType) {
        return OutboxEvent.builder()
                .id(UUID.randomUUID())
                .correlationId(UUID.randomUUID())
                .payload("{}")
                .eventType(eventType)
                .status(EventStatus.PENDING)
                .build();
    }
}
