package com.app.notificationservice.notification.infrastructure.rabbitmq;

import org.springframework.amqp.rabbit.annotation.RabbitHandler;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.app.notificationservice.notification.application.usecase.CreateFollowNotificationUseCase;
import com.app.notificationservice.notification.application.usecase.RemoveNotificationsUseCase;
import com.app.notificationservice.notification.infrastructure.events.UserBlockedEvent;
import com.app.notificationservice.notification.infrastructure.events.UserFollowedEvent;
import com.app.notificationservice.notification.infrastructure.events.UserRegisteredEvent;
import com.app.notificationservice.notification.infrastructure.events.UserUpdatedEvent;
import com.app.notificationservice.notification.infrastructure.mapper.UserEventMapper;
import com.app.notificationservice.shared.infrastructure.rabbitmq.config.RabbitMQProperties;
import com.app.notificationservice.shared.infrastructure.rabbitmq.listener.AbstractRabbitMQListenerSupport;
import com.app.notificationservice.shared.infrastructure.repository.ProcessedEventsRepository;
import com.app.notificationservice.user.application.usecase.SyncBlockReadModelUseCase;
import com.app.notificationservice.user.application.usecase.SyncUserReadModelUseCase;

/** q.notification-service.user.fast: user creations and updates, new blocks and new follows. */
@Component
@RabbitListener(queues = "${rabbitmq.queue.user.fast}")
public class UserFastEventsRabbitMQListener extends AbstractRabbitMQListenerSupport {

    private final SyncUserReadModelUseCase syncUserReadModelUseCase;
    private final SyncBlockReadModelUseCase syncBlockReadModelUseCase;
    private final CreateFollowNotificationUseCase createFollowNotificationUseCase;
    private final RemoveNotificationsUseCase removeNotificationsUseCase;
    private final UserEventMapper userEventMapper;

    public UserFastEventsRabbitMQListener(
            SyncUserReadModelUseCase syncUserReadModelUseCase,
            SyncBlockReadModelUseCase syncBlockReadModelUseCase,
            CreateFollowNotificationUseCase createFollowNotificationUseCase,
            RemoveNotificationsUseCase removeNotificationsUseCase,
            UserEventMapper userEventMapper,
            ProcessedEventsRepository processedEventsRepository,
            RabbitMQProperties rabbitMQProperties) {
        super(processedEventsRepository, rabbitMQProperties);
        this.syncUserReadModelUseCase = syncUserReadModelUseCase;
        this.syncBlockReadModelUseCase = syncBlockReadModelUseCase;
        this.createFollowNotificationUseCase = createFollowNotificationUseCase;
        this.removeNotificationsUseCase = removeNotificationsUseCase;
        this.userEventMapper = userEventMapper;
    }

    @Transactional
    @RabbitHandler
    public void onUserRegistered(UserRegisteredEvent event) {
        validateUserRegisteredEvent(event);
        if (isDuplicateEvent(event.id(), event.correlationId())) {
            return;
        }

        syncUserReadModelUseCase.register(userEventMapper.toCommand(event));
        setEventAsProcessed(event.id(), event.correlationId(), UserRegisteredEvent.class.getSimpleName());
    }

    @Transactional
    @RabbitHandler
    public void onUserUpdated(UserUpdatedEvent event) {
        validateUserUpdatedEvent(event);
        if (isDuplicateEvent(event.id(), event.correlationId())) {
            return;
        }

        syncUserReadModelUseCase.update(userEventMapper.toCommand(event));
        setEventAsProcessed(event.id(), event.correlationId(), UserUpdatedEvent.class.getSimpleName());
    }

    @Transactional
    @RabbitHandler
    public void onUserBlocked(UserBlockedEvent event) {
        validateUserBlockedEvent(event);
        if (isDuplicateEvent(event.id(), event.correlationId())) {
            return;
        }

        syncBlockReadModelUseCase.block(userEventMapper.toCommand(event));
        removeNotificationsUseCase.remove(userEventMapper.toRemoveNotificationsCommand(event));
        setEventAsProcessed(event.id(), event.correlationId(), UserBlockedEvent.class.getSimpleName());
    }

    @Transactional
    @RabbitHandler
    public void onUserFollowed(UserFollowedEvent event) {
        validateUserFollowedEvent(event);
        if (isDuplicateEvent(event.id(), event.correlationId())) {
            return;
        }

        createFollowNotificationUseCase.create(userEventMapper.toCommand(event));
        setEventAsProcessed(event.id(), event.correlationId(), UserFollowedEvent.class.getSimpleName());
    }

    @RabbitHandler(isDefault = true)
    public void onUnsupportedEvent(Object ignored) {
        throw rejectToDlq(new IllegalArgumentException("Unsupported fast user event payload"));
    }

    private void validateUserRegisteredEvent(UserRegisteredEvent event) {
        validateEventEnvelope(event);
        requireField(event.userId(), "userId");
        requireText(event.username(), "username");
    }

    private void validateUserUpdatedEvent(UserUpdatedEvent event) {
        validateEventEnvelope(event);
        requireField(event.userId(), "userId");
        requireText(event.username(), "username");
    }

    private void validateUserBlockedEvent(UserBlockedEvent event) {
        validateEventEnvelope(event);
        requireField(event.blockerUserId(), "blockerUserId");
        requireField(event.blockedUserId(), "blockedUserId");
        requireDistinctUsers(event.blockerUserId(), event.blockedUserId(), "blocker and blocked");
    }

    private void validateUserFollowedEvent(UserFollowedEvent event) {
        validateEventEnvelope(event);
        requireField(event.followerUserId(), "followerUserId");
        requireField(event.followedUserId(), "followedUserId");
        requireDistinctUsers(event.followerUserId(), event.followedUserId(), "follower and followed");
    }
}
