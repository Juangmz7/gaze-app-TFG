package com.app.notificationservice.notification.infrastructure.rabbitmq;

import org.springframework.amqp.rabbit.annotation.RabbitHandler;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.app.notificationservice.notification.application.usecase.RemoveNotificationsUseCase;
import com.app.notificationservice.notification.infrastructure.events.UserDeletedEvent;
import com.app.notificationservice.notification.infrastructure.events.UserUnblockedEvent;
import com.app.notificationservice.notification.infrastructure.events.UserUnfollowedEvent;
import com.app.notificationservice.notification.infrastructure.mapper.UserEventMapper;
import com.app.notificationservice.shared.infrastructure.rabbitmq.config.RabbitMQProperties;
import com.app.notificationservice.shared.infrastructure.rabbitmq.listener.AbstractRabbitMQListenerSupport;
import com.app.notificationservice.shared.infrastructure.repository.ProcessedEventsRepository;
import com.app.notificationservice.user.application.usecase.SyncBlockReadModelUseCase;
import com.app.notificationservice.user.application.usecase.SyncUserReadModelUseCase;

/** q.notification-service.user.slow: user deletions, removed blocks and unfollows. */
@Component
@RabbitListener(queues = "${rabbitmq.queue.user.slow}")
public class UserSlowEventsRabbitMQListener extends AbstractRabbitMQListenerSupport {

    private final SyncUserReadModelUseCase syncUserReadModelUseCase;
    private final SyncBlockReadModelUseCase syncBlockReadModelUseCase;
    private final RemoveNotificationsUseCase removeNotificationsUseCase;
    private final UserEventMapper userEventMapper;

    public UserSlowEventsRabbitMQListener(
            SyncUserReadModelUseCase syncUserReadModelUseCase,
            SyncBlockReadModelUseCase syncBlockReadModelUseCase,
            RemoveNotificationsUseCase removeNotificationsUseCase,
            UserEventMapper userEventMapper,
            ProcessedEventsRepository processedEventsRepository,
            RabbitMQProperties rabbitMQProperties) {
        super(processedEventsRepository, rabbitMQProperties);
        this.syncUserReadModelUseCase = syncUserReadModelUseCase;
        this.syncBlockReadModelUseCase = syncBlockReadModelUseCase;
        this.removeNotificationsUseCase = removeNotificationsUseCase;
        this.userEventMapper = userEventMapper;
    }

    @Transactional
    @RabbitHandler
    public void onUserDeleted(UserDeletedEvent event) {
        validateEventEnvelope(event);
        requireField(event.userId(), "userId");
        if (isDuplicateEvent(event.id(), event.correlationId())) {
            return;
        }

        syncUserReadModelUseCase.delete(userEventMapper.toCommand(event));
        removeNotificationsUseCase.remove(userEventMapper.toRemoveNotificationsCommand(event));
        setEventAsProcessed(event.id(), event.correlationId(), UserDeletedEvent.class.getSimpleName());
    }

    @Transactional
    @RabbitHandler
    public void onUserUnblocked(UserUnblockedEvent event) {
        validateEventEnvelope(event);
        requireField(event.blockerUserId(), "blockerUserId");
        requireField(event.blockedUserId(), "blockedUserId");
        requireDistinctUsers(event.blockerUserId(), event.blockedUserId(), "blocker and blocked");
        if (isDuplicateEvent(event.id(), event.correlationId())) {
            return;
        }

        syncBlockReadModelUseCase.unblock(userEventMapper.toCommand(event));
        setEventAsProcessed(event.id(), event.correlationId(), UserUnblockedEvent.class.getSimpleName());
    }

    @Transactional
    @RabbitHandler
    public void onUserUnfollowed(UserUnfollowedEvent event) {
        validateEventEnvelope(event);
        requireField(event.followerUserId(), "followerUserId");
        requireField(event.followedUserId(), "followedUserId");
        requireDistinctUsers(event.followerUserId(), event.followedUserId(), "follower and followed");
        if (isDuplicateEvent(event.id(), event.correlationId())) {
            return;
        }

        removeNotificationsUseCase.remove(userEventMapper.toRemoveNotificationsCommand(event));
        setEventAsProcessed(event.id(), event.correlationId(), UserUnfollowedEvent.class.getSimpleName());
    }

    @RabbitHandler(isDefault = true)
    public void onUnsupportedEvent(Object ignored) {
        throw rejectToDlq(new IllegalArgumentException("Unsupported slow user event payload"));
    }
}
