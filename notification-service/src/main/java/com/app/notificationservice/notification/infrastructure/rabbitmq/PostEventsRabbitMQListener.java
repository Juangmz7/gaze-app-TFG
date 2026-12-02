package com.app.notificationservice.notification.infrastructure.rabbitmq;

import java.util.UUID;

import org.springframework.amqp.rabbit.annotation.RabbitHandler;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.support.AmqpHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.app.notificationservice.content.application.usecase.SyncCollabReadModelUseCase;
import com.app.notificationservice.content.application.usecase.SyncCommentReadModelUseCase;
import com.app.notificationservice.content.application.usecase.SyncPostReadModelUseCase;
import com.app.notificationservice.notification.application.usecase.CreateCollabRequestAnsweredNotificationUseCase;
import com.app.notificationservice.notification.application.usecase.CreateCollabRequestNotificationUseCase;
import com.app.notificationservice.notification.application.usecase.CreateCommentLikeNotificationUseCase;
import com.app.notificationservice.notification.application.usecase.CreateCommentNotificationsUseCase;
import com.app.notificationservice.notification.application.usecase.CreatePostLikeNotificationUseCase;
import com.app.notificationservice.notification.application.usecase.CreatePostShareNotificationUseCase;
import com.app.notificationservice.notification.application.usecase.RemoveNotificationsUseCase;
import com.app.notificationservice.notification.infrastructure.events.CollabClosedEvent;
import com.app.notificationservice.notification.infrastructure.events.CollabDeletedEvent;
import com.app.notificationservice.notification.infrastructure.events.CollabJoinRequestAcceptedEvent;
import com.app.notificationservice.notification.infrastructure.events.CollabJoinRequestCreatedEvent;
import com.app.notificationservice.notification.infrastructure.events.CollabJoinRequestDeclinedEvent;
import com.app.notificationservice.notification.infrastructure.events.CollabJoinRequestDeletedEvent;
import com.app.notificationservice.notification.infrastructure.events.CollabOpenedEvent;
import com.app.notificationservice.notification.infrastructure.events.CommentCreatedEvent;
import com.app.notificationservice.notification.infrastructure.events.CommentDeletedEvent;
import com.app.notificationservice.notification.infrastructure.events.CommentUpdatedEvent;
import com.app.notificationservice.notification.infrastructure.events.PostCommentLikeCreatedEvent;
import com.app.notificationservice.notification.infrastructure.events.PostCommentLikeDeletedEvent;
import com.app.notificationservice.notification.infrastructure.events.PostCreatedEvent;
import com.app.notificationservice.notification.infrastructure.events.PostDeletedEvent;
import com.app.notificationservice.notification.infrastructure.events.PostLikeCreatedEvent;
import com.app.notificationservice.notification.infrastructure.events.PostLikeDeletedEvent;
import com.app.notificationservice.notification.infrastructure.events.PostShareDeletedEvent;
import com.app.notificationservice.notification.infrastructure.events.PostSharedEvent;
import com.app.notificationservice.notification.infrastructure.events.PostUpdatedEvent;
import com.app.notificationservice.notification.infrastructure.mapper.PostEventMapper;
import com.app.notificationservice.shared.infrastructure.rabbitmq.config.RabbitMQProperties;
import com.app.notificationservice.shared.infrastructure.rabbitmq.listener.AbstractRabbitMQListenerSupport;
import com.app.notificationservice.shared.infrastructure.repository.ProcessedEventsRepository;

/**
 * q.notification-service.post: every post-command-service event this service uses, in one queue so a
 * post, comment or collab is projected before the events that refer to it.
 */
@Component
@RabbitListener(queues = "${rabbitmq.queue.post}")
public class PostEventsRabbitMQListener extends AbstractRabbitMQListenerSupport {

    private final SyncPostReadModelUseCase syncPostReadModelUseCase;
    private final SyncCommentReadModelUseCase syncCommentReadModelUseCase;
    private final SyncCollabReadModelUseCase syncCollabReadModelUseCase;
    private final CreatePostLikeNotificationUseCase createPostLikeNotificationUseCase;
    private final CreateCommentNotificationsUseCase createCommentNotificationsUseCase;
    private final CreateCommentLikeNotificationUseCase createCommentLikeNotificationUseCase;
    private final CreatePostShareNotificationUseCase createPostShareNotificationUseCase;
    private final CreateCollabRequestNotificationUseCase createCollabRequestNotificationUseCase;
    private final CreateCollabRequestAnsweredNotificationUseCase createCollabRequestAnsweredNotificationUseCase;
    private final RemoveNotificationsUseCase removeNotificationsUseCase;
    private final PostEventMapper postEventMapper;

    public PostEventsRabbitMQListener(
            SyncPostReadModelUseCase syncPostReadModelUseCase,
            SyncCommentReadModelUseCase syncCommentReadModelUseCase,
            SyncCollabReadModelUseCase syncCollabReadModelUseCase,
            CreatePostLikeNotificationUseCase createPostLikeNotificationUseCase,
            CreateCommentNotificationsUseCase createCommentNotificationsUseCase,
            CreateCommentLikeNotificationUseCase createCommentLikeNotificationUseCase,
            CreatePostShareNotificationUseCase createPostShareNotificationUseCase,
            CreateCollabRequestNotificationUseCase createCollabRequestNotificationUseCase,
            CreateCollabRequestAnsweredNotificationUseCase createCollabRequestAnsweredNotificationUseCase,
            RemoveNotificationsUseCase removeNotificationsUseCase,
            PostEventMapper postEventMapper,
            ProcessedEventsRepository processedEventsRepository,
            RabbitMQProperties rabbitMQProperties) {
        super(processedEventsRepository, rabbitMQProperties);
        this.syncPostReadModelUseCase = syncPostReadModelUseCase;
        this.syncCommentReadModelUseCase = syncCommentReadModelUseCase;
        this.syncCollabReadModelUseCase = syncCollabReadModelUseCase;
        this.createPostLikeNotificationUseCase = createPostLikeNotificationUseCase;
        this.createCommentNotificationsUseCase = createCommentNotificationsUseCase;
        this.createCommentLikeNotificationUseCase = createCommentLikeNotificationUseCase;
        this.createPostShareNotificationUseCase = createPostShareNotificationUseCase;
        this.createCollabRequestNotificationUseCase = createCollabRequestNotificationUseCase;
        this.createCollabRequestAnsweredNotificationUseCase = createCollabRequestAnsweredNotificationUseCase;
        this.removeNotificationsUseCase = removeNotificationsUseCase;
        this.postEventMapper = postEventMapper;
    }

    @Transactional
    @RabbitHandler
    public void onPostCreated(PostCreatedEvent event) {
        validateEventEnvelope(event);
        requireField(event.postId(), "postId");
        requireField(event.userId(), "userId");
        if (isDuplicateEvent(event.id(), event.correlationId())) {
            return;
        }

        syncPostReadModelUseCase.sync(postEventMapper.toCommand(event));
        setEventAsProcessed(event.id(), event.correlationId(), PostCreatedEvent.class.getSimpleName());
    }

    @Transactional
    @RabbitHandler
    public void onPostUpdated(PostUpdatedEvent event) {
        validateEventEnvelope(event);
        requireField(event.postId(), "postId");
        requireField(event.userId(), "userId");
        if (isDuplicateEvent(event.id(), event.correlationId())) {
            return;
        }

        syncPostReadModelUseCase.sync(postEventMapper.toCommand(event));
        setEventAsProcessed(event.id(), event.correlationId(), PostUpdatedEvent.class.getSimpleName());
    }

    @Transactional
    @RabbitHandler
    public void onPostDeleted(PostDeletedEvent event) {
        validateEventEnvelope(event);
        requireField(event.postId(), "postId");
        requireField(event.userId(), "userId");
        if (isDuplicateEvent(event.id(), event.correlationId())) {
            return;
        }

        syncPostReadModelUseCase.delete(postEventMapper.toCommand(event));
        removeNotificationsUseCase.remove(postEventMapper.toRemoveNotificationsCommand(event));
        setEventAsProcessed(event.id(), event.correlationId(), PostDeletedEvent.class.getSimpleName());
    }

    @Transactional
    @RabbitHandler
    public void onPostLikeCreated(PostLikeCreatedEvent event) {
        validateEventEnvelope(event);
        requireField(event.postId(), "postId");
        requireField(event.userId(), "userId");
        if (isDuplicateEvent(event.id(), event.correlationId())) {
            return;
        }

        createPostLikeNotificationUseCase.create(postEventMapper.toCommand(event));
        setEventAsProcessed(event.id(), event.correlationId(), PostLikeCreatedEvent.class.getSimpleName());
    }

    @Transactional
    @RabbitHandler
    public void onPostLikeDeleted(PostLikeDeletedEvent event) {
        validateEventEnvelope(event);
        requireField(event.postId(), "postId");
        requireField(event.userId(), "userId");
        if (isDuplicateEvent(event.id(), event.correlationId())) {
            return;
        }

        removeNotificationsUseCase.remove(postEventMapper.toRemoveNotificationsCommand(event));
        setEventAsProcessed(event.id(), event.correlationId(), PostLikeDeletedEvent.class.getSimpleName());
    }

    @Transactional
    @RabbitHandler
    public void onCommentCreated(CommentCreatedEvent event) {
        validateEventEnvelope(event);
        requireField(event.commentId(), "commentId");
        requireField(event.postId(), "postId");
        requireField(event.userId(), "userId");
        if (isDuplicateEvent(event.id(), event.correlationId())) {
            return;
        }

        syncCommentReadModelUseCase.sync(postEventMapper.toSyncCommand(event));
        createCommentNotificationsUseCase.create(postEventMapper.toCommand(event));
        setEventAsProcessed(event.id(), event.correlationId(), CommentCreatedEvent.class.getSimpleName());
    }

    /**
     * CommentUpdatedEvent carries no envelope: its id and correlation id are the AMQP message id
     * (the producer's outbox id) and correlation id, and its updatedAt orders it.
     */
    @Transactional
    @RabbitHandler
    public void onCommentUpdated(
            CommentUpdatedEvent event,
            @Header(name = AmqpHeaders.MESSAGE_ID, required = false) String messageId,
            @Header(name = AmqpHeaders.CORRELATION_ID, required = false) String correlationIdHeader) {
        var eventId = parseHeaderId(messageId, "message id");
        var correlationId = parseHeaderId(correlationIdHeader, "correlation id");
        requireField(event, "payload");
        requireField(event.commentId(), "commentId");
        requireField(event.postId(), "postId");
        requireField(event.userId(), "userId");
        requireField(event.updatedAt(), "updatedAt");
        if (isDuplicateEvent(eventId, correlationId)) {
            return;
        }

        syncCommentReadModelUseCase.sync(postEventMapper.toCommand(event, eventId, correlationId));
        setEventAsProcessed(eventId, correlationId, CommentUpdatedEvent.class.getSimpleName());
    }

    @Transactional
    @RabbitHandler
    public void onCommentDeleted(CommentDeletedEvent event) {
        validateEventEnvelope(event);
        requireField(event.commentId(), "commentId");
        requireField(event.postId(), "postId");
        requireField(event.userId(), "userId");
        if (isDuplicateEvent(event.id(), event.correlationId())) {
            return;
        }

        syncCommentReadModelUseCase.delete(postEventMapper.toCommand(event));
        removeNotificationsUseCase.remove(postEventMapper.toRemoveNotificationsCommand(event));
        setEventAsProcessed(event.id(), event.correlationId(), CommentDeletedEvent.class.getSimpleName());
    }

    @Transactional
    @RabbitHandler
    public void onCommentLikeCreated(PostCommentLikeCreatedEvent event) {
        validateEventEnvelope(event);
        requireField(event.commentId(), "commentId");
        requireField(event.userId(), "userId");
        if (isDuplicateEvent(event.id(), event.correlationId())) {
            return;
        }

        createCommentLikeNotificationUseCase.create(postEventMapper.toCommand(event));
        setEventAsProcessed(event.id(), event.correlationId(), PostCommentLikeCreatedEvent.class.getSimpleName());
    }

    @Transactional
    @RabbitHandler
    public void onCommentLikeDeleted(PostCommentLikeDeletedEvent event) {
        validateEventEnvelope(event);
        requireField(event.commentId(), "commentId");
        requireField(event.userId(), "userId");
        if (isDuplicateEvent(event.id(), event.correlationId())) {
            return;
        }

        removeNotificationsUseCase.remove(postEventMapper.toRemoveNotificationsCommand(event));
        setEventAsProcessed(event.id(), event.correlationId(), PostCommentLikeDeletedEvent.class.getSimpleName());
    }

    @Transactional
    @RabbitHandler
    public void onPostShared(PostSharedEvent event) {
        validateEventEnvelope(event);
        requireField(event.postId(), "postId");
        requireField(event.userId(), "userId");
        if (isDuplicateEvent(event.id(), event.correlationId())) {
            return;
        }

        createPostShareNotificationUseCase.create(postEventMapper.toCommand(event));
        setEventAsProcessed(event.id(), event.correlationId(), PostSharedEvent.class.getSimpleName());
    }

    @Transactional
    @RabbitHandler
    public void onPostShareDeleted(PostShareDeletedEvent event) {
        validateEventEnvelope(event);
        requireField(event.postId(), "postId");
        requireField(event.userId(), "userId");
        if (isDuplicateEvent(event.id(), event.correlationId())) {
            return;
        }

        removeNotificationsUseCase.remove(postEventMapper.toRemoveNotificationsCommand(event));
        setEventAsProcessed(event.id(), event.correlationId(), PostShareDeletedEvent.class.getSimpleName());
    }

    @Transactional
    @RabbitHandler
    public void onCollabOpened(CollabOpenedEvent event) {
        validateEventEnvelope(event);
        requireField(event.collabId(), "collabId");
        requireField(event.createdBy(), "createdBy");
        if (isDuplicateEvent(event.id(), event.correlationId())) {
            return;
        }

        syncCollabReadModelUseCase.sync(postEventMapper.toCommand(event));
        setEventAsProcessed(event.id(), event.correlationId(), CollabOpenedEvent.class.getSimpleName());
    }

    @Transactional
    @RabbitHandler
    public void onCollabClosed(CollabClosedEvent event) {
        validateEventEnvelope(event);
        requireField(event.collabId(), "collabId");
        requireField(event.createdBy(), "createdBy");
        if (isDuplicateEvent(event.id(), event.correlationId())) {
            return;
        }

        syncCollabReadModelUseCase.sync(postEventMapper.toCommand(event));
        setEventAsProcessed(event.id(), event.correlationId(), CollabClosedEvent.class.getSimpleName());
    }

    @Transactional
    @RabbitHandler
    public void onCollabDeleted(CollabDeletedEvent event) {
        validateEventEnvelope(event);
        requireField(event.collabId(), "collabId");
        if (isDuplicateEvent(event.id(), event.correlationId())) {
            return;
        }

        syncCollabReadModelUseCase.delete(postEventMapper.toCommand(event));
        removeNotificationsUseCase.remove(postEventMapper.toRemoveNotificationsCommand(event));
        setEventAsProcessed(event.id(), event.correlationId(), CollabDeletedEvent.class.getSimpleName());
    }

    @Transactional
    @RabbitHandler
    public void onCollabJoinRequestCreated(CollabJoinRequestCreatedEvent event) {
        validateEventEnvelope(event);
        requireField(event.collabId(), "collabId");
        requireField(event.userId(), "userId");
        if (isDuplicateEvent(event.id(), event.correlationId())) {
            return;
        }

        createCollabRequestNotificationUseCase.create(postEventMapper.toCommand(event));
        setEventAsProcessed(event.id(), event.correlationId(), CollabJoinRequestCreatedEvent.class.getSimpleName());
    }

    @Transactional
    @RabbitHandler
    public void onCollabJoinRequestAccepted(CollabJoinRequestAcceptedEvent event) {
        validateEventEnvelope(event);
        requireField(event.collabId(), "collabId");
        requireField(event.userId(), "userId");
        requireField(event.acceptedBy(), "acceptedBy");
        if (isDuplicateEvent(event.id(), event.correlationId())) {
            return;
        }

        removeNotificationsUseCase.remove(postEventMapper.toRemoveNotificationsCommand(event));
        createCollabRequestAnsweredNotificationUseCase.create(postEventMapper.toCommand(event));
        setEventAsProcessed(event.id(), event.correlationId(), CollabJoinRequestAcceptedEvent.class.getSimpleName());
    }

    @Transactional
    @RabbitHandler
    public void onCollabJoinRequestDeclined(CollabJoinRequestDeclinedEvent event) {
        validateEventEnvelope(event);
        requireField(event.collabId(), "collabId");
        requireField(event.userId(), "userId");
        requireField(event.declinedBy(), "declinedBy");
        if (isDuplicateEvent(event.id(), event.correlationId())) {
            return;
        }

        removeNotificationsUseCase.remove(postEventMapper.toRemoveNotificationsCommand(event));
        createCollabRequestAnsweredNotificationUseCase.create(postEventMapper.toCommand(event));
        setEventAsProcessed(event.id(), event.correlationId(), CollabJoinRequestDeclinedEvent.class.getSimpleName());
    }

    @Transactional
    @RabbitHandler
    public void onCollabJoinRequestDeleted(CollabJoinRequestDeletedEvent event) {
        validateEventEnvelope(event);
        requireField(event.collabId(), "collabId");
        requireField(event.userId(), "userId");
        if (isDuplicateEvent(event.id(), event.correlationId())) {
            return;
        }

        removeNotificationsUseCase.remove(postEventMapper.toRemoveNotificationsCommand(event));
        setEventAsProcessed(event.id(), event.correlationId(), CollabJoinRequestDeletedEvent.class.getSimpleName());
    }

    @RabbitHandler(isDefault = true)
    public void onUnsupportedEvent(Object ignored) {
        throw rejectToDlq(new IllegalArgumentException("Unsupported post event payload"));
    }

    private static UUID parseHeaderId(String value, String headerName) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(String.format("message %s must not be blank", headerName));
        }
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException(String.format("message %s must be a UUID", headerName), exception);
        }
    }
}
