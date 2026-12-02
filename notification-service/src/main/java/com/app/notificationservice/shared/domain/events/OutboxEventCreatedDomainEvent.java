package com.app.notificationservice.shared.domain.events;

import java.util.UUID;

public record OutboxEventCreatedDomainEvent(UUID id) implements DomainEvent {
}
