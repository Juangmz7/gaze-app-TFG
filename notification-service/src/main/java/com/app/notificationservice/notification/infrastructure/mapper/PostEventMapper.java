package com.app.notificationservice.notification.infrastructure.mapper;

import java.util.UUID;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import com.app.notificationservice.content.application.commands.DeleteCollabCommand;
import com.app.notificationservice.content.application.commands.DeleteCommentCommand;
import com.app.notificationservice.content.application.commands.DeletePostCommand;
import com.app.notificationservice.content.application.commands.SyncCollabCommand;
import com.app.notificationservice.content.application.commands.SyncCommentCommand;
import com.app.notificationservice.content.application.commands.SyncPostCommand;
import com.app.notificationservice.content.domain.model.PostMedia;
import com.app.notificationservice.notification.application.commands.CreateCollabRequestAnsweredNotificationCommand;
import com.app.notificationservice.notification.application.commands.CreateCollabRequestNotificationCommand;
import com.app.notificationservice.notification.application.commands.CreateCommentLikeNotificationCommand;
import com.app.notificationservice.notification.application.commands.CreateCommentNotificationsCommand;
import com.app.notificationservice.notification.application.commands.CreatePostLikeNotificationCommand;
import com.app.notificationservice.notification.application.commands.CreatePostShareNotificationCommand;
import com.app.notificationservice.notification.application.commands.RemoveNotificationsCommand;
import com.app.notificationservice.notification.domain.model.NotificationRemoval;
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
import com.app.notificationservice.notification.infrastructure.events.PostMediaEventPayload;
import com.app.notificationservice.notification.infrastructure.events.PostShareDeletedEvent;
import com.app.notificationservice.notification.infrastructure.events.PostSharedEvent;
import com.app.notificationservice.notification.infrastructure.events.PostUpdatedEvent;

/** post-command-service events (x.post.events) to application commands. */
@Mapper(componentModel = "spring", imports = NotificationRemoval.class)
public interface PostEventMapper {

    @Mapping(target = "eventId", source = "id")
    @Mapping(target = "ownerId", source = "userId")
    @Mapping(target = "caption", source = "description")
    SyncPostCommand toCommand(PostCreatedEvent event);

    @Mapping(target = "eventId", source = "id")
    @Mapping(target = "ownerId", source = "userId")
    @Mapping(target = "caption", source = "description")
    SyncPostCommand toCommand(PostUpdatedEvent event);

    PostMedia toPostMedia(PostMediaEventPayload media);

    @Mapping(target = "eventId", source = "id")
    @Mapping(target = "ownerId", source = "userId")
    DeletePostCommand toCommand(PostDeletedEvent event);

    @Mapping(target = "eventId", source = "id")
    @Mapping(target = "removal", expression = "java(NotificationRemoval.post(event.postId()))")
    RemoveNotificationsCommand toRemoveNotificationsCommand(PostDeletedEvent event);

    @Mapping(target = "eventId", source = "id")
    @Mapping(target = "likerId", source = "userId")
    CreatePostLikeNotificationCommand toCommand(PostLikeCreatedEvent event);

    @Mapping(target = "eventId", source = "id")
    @Mapping(target = "removal", expression = "java(NotificationRemoval.postLike(event.userId(), event.postId()))")
    RemoveNotificationsCommand toRemoveNotificationsCommand(PostLikeDeletedEvent event);

    @Mapping(target = "eventId", source = "id")
    @Mapping(target = "sharerId", source = "userId")
    CreatePostShareNotificationCommand toCommand(PostSharedEvent event);

    @Mapping(target = "eventId", source = "id")
    @Mapping(target = "removal", expression = "java(NotificationRemoval.postShare(event.userId(), event.postId()))")
    RemoveNotificationsCommand toRemoveNotificationsCommand(PostShareDeletedEvent event);

    @Mapping(target = "eventId", source = "id")
    @Mapping(target = "authorId", source = "userId")
    @Mapping(target = "version",
            expression = "java(event.updatedAt() != null ? event.updatedAt() : event.occurredAt())")
    SyncCommentCommand toSyncCommand(CommentCreatedEvent event);

    @Mapping(target = "eventId", source = "id")
    @Mapping(target = "authorId", source = "userId")
    CreateCommentNotificationsCommand toCommand(CommentCreatedEvent event);

    @Mapping(target = "eventId", source = "eventId")
    @Mapping(target = "correlationId", source = "correlationId")
    @Mapping(target = "commentId", source = "event.commentId")
    @Mapping(target = "postId", source = "event.postId")
    @Mapping(target = "authorId", source = "event.userId")
    @Mapping(target = "content", source = "event.content")
    @Mapping(target = "replyTo", source = "event.replyTo")
    @Mapping(target = "version", source = "event.updatedAt")
    SyncCommentCommand toCommand(CommentUpdatedEvent event, UUID eventId, UUID correlationId);

    @Mapping(target = "eventId", source = "id")
    @Mapping(target = "authorId", source = "userId")
    DeleteCommentCommand toCommand(CommentDeletedEvent event);

    @Mapping(target = "eventId", source = "id")
    @Mapping(target = "removal", expression = "java(NotificationRemoval.comment(event.commentId()))")
    RemoveNotificationsCommand toRemoveNotificationsCommand(CommentDeletedEvent event);

    @Mapping(target = "eventId", source = "id")
    @Mapping(target = "likerId", source = "userId")
    CreateCommentLikeNotificationCommand toCommand(PostCommentLikeCreatedEvent event);

    @Mapping(target = "eventId", source = "id")
    @Mapping(target = "removal",
            expression = "java(NotificationRemoval.commentLike(event.userId(), event.commentId()))")
    RemoveNotificationsCommand toRemoveNotificationsCommand(PostCommentLikeDeletedEvent event);

    @Mapping(target = "eventId", source = "id")
    @Mapping(target = "ownerId", source = "createdBy")
    @Mapping(target = "status", source = "collabStatus")
    SyncCollabCommand toCommand(CollabOpenedEvent event);

    @Mapping(target = "eventId", source = "id")
    @Mapping(target = "ownerId", source = "createdBy")
    @Mapping(target = "status", source = "collabStatus")
    SyncCollabCommand toCommand(CollabClosedEvent event);

    @Mapping(target = "eventId", source = "id")
    DeleteCollabCommand toCommand(CollabDeletedEvent event);

    @Mapping(target = "eventId", source = "id")
    @Mapping(target = "removal", expression = "java(NotificationRemoval.collab(event.collabId()))")
    RemoveNotificationsCommand toRemoveNotificationsCommand(CollabDeletedEvent event);

    @Mapping(target = "eventId", source = "id")
    @Mapping(target = "requesterId", source = "userId")
    CreateCollabRequestNotificationCommand toCommand(CollabJoinRequestCreatedEvent event);

    @Mapping(target = "eventId", source = "id")
    @Mapping(target = "requesterId", source = "userId")
    @Mapping(target = "answeredBy", source = "acceptedBy")
    @Mapping(target = "accepted", constant = "true")
    CreateCollabRequestAnsweredNotificationCommand toCommand(CollabJoinRequestAcceptedEvent event);

    @Mapping(target = "eventId", source = "id")
    @Mapping(target = "requesterId", source = "userId")
    @Mapping(target = "answeredBy", source = "declinedBy")
    @Mapping(target = "accepted", constant = "false")
    CreateCollabRequestAnsweredNotificationCommand toCommand(CollabJoinRequestDeclinedEvent event);

    @Mapping(target = "eventId", source = "id")
    @Mapping(target = "removal",
            expression = "java(NotificationRemoval.collabRequest(event.userId(), event.collabId()))")
    RemoveNotificationsCommand toRemoveNotificationsCommand(CollabJoinRequestAcceptedEvent event);

    @Mapping(target = "eventId", source = "id")
    @Mapping(target = "removal",
            expression = "java(NotificationRemoval.collabRequest(event.userId(), event.collabId()))")
    RemoveNotificationsCommand toRemoveNotificationsCommand(CollabJoinRequestDeclinedEvent event);

    @Mapping(target = "eventId", source = "id")
    @Mapping(target = "removal",
            expression = "java(NotificationRemoval.collabRequest(event.userId(), event.collabId()))")
    RemoveNotificationsCommand toRemoveNotificationsCommand(CollabJoinRequestDeletedEvent event);
}
