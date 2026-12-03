package com.app.notificationservice.notification.application.usecase;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.app.notificationservice.notification.application.commands.CreateNotificationCommand;
import com.app.notificationservice.notification.application.repository.NotificationGroupRepository;
import com.app.notificationservice.notification.application.repository.NotificationRepository;
import com.app.notificationservice.notification.domain.events.NotificationCreatedDomainEvent;
import com.app.notificationservice.notification.domain.model.Notification;
import com.app.notificationservice.notification.domain.model.valueobj.ActorId;
import com.app.notificationservice.notification.domain.model.valueobj.NotificationGroupId;
import com.app.notificationservice.notification.domain.model.valueobj.RecipientId;
import com.app.notificationservice.notification.domain.model.valueobj.SourceEventId;
import com.app.notificationservice.user.application.repository.BlockReadModelRepository;
import com.app.notificationservice.user.application.repository.UserReadModelRepository;

/**
 * The single entry point that stores notifications: applies the rules every type shares (never the
 * actor, never across a block, never an inactive recipient), inserts the row idempotently and, only
 * when it was inserted, aggregates it into its inbox group in the same transaction.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CreateNotificationUseCase {

    private final NotificationRepository notificationRepository;
    private final NotificationGroupRepository notificationGroupRepository;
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

        var groupId = aggregateIntoGroup(notification);

        applicationEventPublisher.publishEvent(
                new NotificationCreatedDomainEvent(notification.id().value(), groupId.value()));
        log.info("Created {} notification {} in group {} for recipient {} from actor {}, event: {}, "
                        + "correlationId: {}",
                command.type(), notification.id().value(), groupId.value(), command.recipientId(),
                command.actorId(), command.eventId(), command.correlationId());
        return true;
    }

    /*
     * The upsert locks the group row; the recompute is a separate statement, so under READ COMMITTED it
     * reads every notification committed by the consumers that held the lock before.
     */
    private NotificationGroupId aggregateIntoGroup(Notification notification) {
        var groupId = notificationGroupRepository.upsertFor(notification);
        notificationRepository.assignGroup(notification.id(), groupId);
        notificationGroupRepository.recomputeAfterNewActivity(groupId);
        return groupId;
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
