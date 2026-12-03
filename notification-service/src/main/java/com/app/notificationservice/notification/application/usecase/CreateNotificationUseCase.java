package com.app.notificationservice.notification.application.usecase;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.app.notificationservice.notification.application.commands.CreateNotificationCommand;
import com.app.notificationservice.notification.application.repository.NotificationRepository;
import com.app.notificationservice.notification.domain.events.NotificationCreatedDomainEvent;
import com.app.notificationservice.notification.domain.model.Notification;
import com.app.notificationservice.notification.domain.model.valueobj.ActorId;
import com.app.notificationservice.notification.domain.model.valueobj.RecipientId;
import com.app.notificationservice.notification.domain.model.valueobj.SourceEventId;
import com.app.notificationservice.user.application.repository.BlockReadModelRepository;
import com.app.notificationservice.user.application.repository.UserReadModelRepository;

/**
 * The single entry point that stores notifications: applies the rules every type shares (never the
 * actor, never across a block, never an inactive recipient) and inserts the row idempotently.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CreateNotificationUseCase {

    private final NotificationRepository notificationRepository;
    private final UserReadModelRepository userReadModelRepository;
    private final BlockReadModelRepository blockReadModelRepository;
    private final ApplicationEventPublisher applicationEventPublisher;

    @Transactional
    public boolean create(CreateNotificationCommand command) {
        if (!isEligible(command)) {
            return false;
        }

        var notification = Notification.create(
                command.type(),
                new SourceEventId(command.eventId()),
                new RecipientId(command.recipientId()),
                new ActorId(command.actorId()),
                command.target(),
                command.occurredAt()
        );
        if (!notificationRepository.insertIfAbsent(notification)) {
            log.info("Skipping {} notification for recipient {}: duplicate, event: {}, correlationId: {}",
                    command.type(), command.recipientId(), command.eventId(), command.correlationId());
            return false;
        }

        applicationEventPublisher.publishEvent(new NotificationCreatedDomainEvent(notification.id().value()));
        log.info("Created {} notification {} for recipient {} from actor {}, event: {}, correlationId: {}",
                command.type(), notification.id().value(), command.recipientId(), command.actorId(),
                command.eventId(), command.correlationId());
        return true;
    }

    private boolean isEligible(CreateNotificationCommand command) {
        if (command.actorId().equals(command.recipientId())) {
            log.info("Skipping {} notification: the actor {} is the recipient (self), event: {}, correlationId: {}",
                    command.type(), command.actorId(), command.eventId(), command.correlationId());
            return false;
        }
        var recipientStatus = userReadModelRepository.findAccountStatus(command.recipientId());
        if (recipientStatus.isPresent() && !recipientStatus.get().canBeNotified()) {
            log.info("Skipping {} notification: recipient {} is not active ({}), event: {}, correlationId: {}",
                    command.type(), command.recipientId(), recipientStatus.get(), command.eventId(),
                    command.correlationId());
            return false;
        }
        if (blockReadModelRepository.existsBetween(command.actorId(), command.recipientId())) {
            log.info("Skipping {} notification: actor {} and recipient {} are blocked, event: {}, correlationId: {}",
                    command.type(), command.actorId(), command.recipientId(), command.eventId(),
                    command.correlationId());
            return false;
        }
        return true;
    }
}
