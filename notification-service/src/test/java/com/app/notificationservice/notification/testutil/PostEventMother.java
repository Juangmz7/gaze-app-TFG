package com.app.notificationservice.notification.testutil;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.UUID;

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

/** Valid post-command-service events, as its outbox publishes them. */
public final class PostEventMother {

    public static final String COVER_THUMBNAIL = "https://blob.example/posts/first-thumb.jpg";

    private PostEventMother() {
    }

    public static PostCreatedEvent postCreated(UUID postId, UUID ownerId) {
        var now = now();
        return PostCreatedEvent.builder()
                .id(UUID.randomUUID()).correlationId(UUID.randomUUID()).occurredAt(now)
                .postId(postId).userId(ownerId).postType("BASIC").description("Golden hour")
                .postTags(Set.of("sunset")).media(media()).createdAt(now).updatedAt(now)
                .build();
    }

    public static PostUpdatedEvent postUpdated(UUID postId, UUID ownerId, String description, Instant occurredAt) {
        return PostUpdatedEvent.builder()
                .id(UUID.randomUUID()).correlationId(UUID.randomUUID()).occurredAt(occurredAt)
                .postId(postId).userId(ownerId).postType("BASIC").description(description)
                .postTags(Set.of()).media(media()).createdAt(occurredAt.minusSeconds(60)).updatedAt(occurredAt)
                .build();
    }

    public static PostDeletedEvent postDeleted(UUID postId, UUID ownerId) {
        return PostDeletedEvent.builder()
                .id(UUID.randomUUID()).correlationId(UUID.randomUUID()).occurredAt(now())
                .postId(postId).userId(ownerId)
                .build();
    }

    public static PostLikeCreatedEvent likeCreated(UUID postId, UUID likerId) {
        return PostLikeCreatedEvent.builder()
                .id(UUID.randomUUID()).correlationId(UUID.randomUUID()).occurredAt(now())
                .postId(postId).userId(likerId).source("HOME_FEED").feedPosition(3).createdAt(now())
                .build();
    }

    public static PostLikeDeletedEvent likeDeleted(UUID postId, UUID likerId) {
        return PostLikeDeletedEvent.builder()
                .id(UUID.randomUUID()).correlationId(UUID.randomUUID()).occurredAt(now())
                .postId(postId).userId(likerId).source("HOME_FEED").feedPosition(3)
                .build();
    }

    public static CommentCreatedEvent commentCreated(UUID commentId, UUID postId, UUID authorId, UUID replyTo) {
        var now = now();
        return CommentCreatedEvent.builder()
                .id(UUID.randomUUID()).correlationId(UUID.randomUUID()).occurredAt(now)
                .commentId(commentId).postId(postId).userId(authorId).content("Love this").replyTo(replyTo)
                .createdAt(now).updatedAt(now)
                .build();
    }

    public static CommentUpdatedEvent commentUpdated(
            UUID commentId, UUID postId, UUID authorId, String content, Instant updatedAt) {
        return CommentUpdatedEvent.builder()
                .commentId(commentId).postId(postId).userId(authorId).content(content)
                .createdAt(updatedAt.minusSeconds(60)).updatedAt(updatedAt)
                .build();
    }

    public static CommentDeletedEvent commentDeleted(UUID commentId, UUID postId, UUID authorId) {
        return CommentDeletedEvent.builder()
                .id(UUID.randomUUID()).correlationId(UUID.randomUUID()).occurredAt(now())
                .commentId(commentId).postId(postId).userId(authorId)
                .build();
    }

    public static PostCommentLikeCreatedEvent commentLikeCreated(UUID postId, UUID commentId, UUID likerId) {
        return PostCommentLikeCreatedEvent.builder()
                .id(UUID.randomUUID()).correlationId(UUID.randomUUID()).occurredAt(now())
                .postId(postId).commentId(commentId).userId(likerId).source("HOME_FEED").feedPosition(0)
                .createdAt(now())
                .build();
    }

    public static PostCommentLikeDeletedEvent commentLikeDeleted(UUID commentId, UUID likerId) {
        return PostCommentLikeDeletedEvent.builder()
                .id(UUID.randomUUID()).correlationId(UUID.randomUUID()).occurredAt(now())
                .commentId(commentId).userId(likerId).source("HOME_FEED").feedPosition(0)
                .build();
    }

    public static PostSharedEvent shared(UUID postId, UUID sharerId) {
        return PostSharedEvent.builder()
                .id(UUID.randomUUID()).correlationId(UUID.randomUUID()).occurredAt(now())
                .postId(postId).userId(sharerId).createdAt(now())
                .build();
    }

    public static PostShareDeletedEvent shareDeleted(UUID postId, UUID sharerId) {
        return PostShareDeletedEvent.builder()
                .id(UUID.randomUUID()).correlationId(UUID.randomUUID()).occurredAt(now())
                .postId(postId).userId(sharerId)
                .build();
    }

    public static CollabOpenedEvent collabOpened(UUID collabId, UUID ownerId, String title) {
        var now = now();
        return CollabOpenedEvent.builder()
                .id(UUID.randomUUID()).correlationId(UUID.randomUUID()).occurredAt(now)
                .collabId(collabId).title(title).createdBy(ownerId).collabStatus("OPEN").collabCreatedAt(now)
                .creatorMemberStatus("ACTIVE").creatorRole("ADMIN").creatorMemberCreatedAt(now)
                .postId(UUID.randomUUID()).userId(ownerId).postCollabId(collabId).postType("COLLAB")
                .description("Looking for a drummer").postTags(Set.of()).media(media())
                .postCreatedAt(now).postUpdatedAt(now).withPostCreated(true)
                .build();
    }

    public static CollabClosedEvent collabClosed(UUID collabId, UUID ownerId, String title) {
        return CollabClosedEvent.builder()
                .id(UUID.randomUUID()).correlationId(UUID.randomUUID()).occurredAt(now())
                .collabId(collabId).title(title).createdBy(ownerId).closedBy(ownerId).collabStatus("CLOSED")
                .collabCreatedAt(now().minusSeconds(3600))
                .build();
    }

    public static CollabDeletedEvent collabDeleted(UUID collabId, UUID actionedBy) {
        return CollabDeletedEvent.builder()
                .id(UUID.randomUUID()).correlationId(UUID.randomUUID()).occurredAt(now())
                .collabId(collabId).actionedBy(actionedBy)
                .build();
    }

    public static CollabJoinRequestCreatedEvent requestCreated(UUID collabId, UUID requesterId) {
        return CollabJoinRequestCreatedEvent.builder()
                .id(UUID.randomUUID()).correlationId(UUID.randomUUID()).occurredAt(now())
                .collabId(collabId).userId(requesterId).status("PENDING").role("MEMBER").createdAt(now())
                .build();
    }

    public static CollabJoinRequestAcceptedEvent requestAccepted(UUID collabId, UUID requesterId, UUID acceptedBy) {
        return CollabJoinRequestAcceptedEvent.builder()
                .id(UUID.randomUUID()).correlationId(UUID.randomUUID()).occurredAt(now())
                .collabId(collabId).userId(requesterId).acceptedBy(acceptedBy).collabMemberStatus("ACTIVE")
                .role("MEMBER").memberCreatedAt(now())
                .build();
    }

    public static CollabJoinRequestDeclinedEvent requestDeclined(UUID collabId, UUID requesterId, UUID declinedBy) {
        return CollabJoinRequestDeclinedEvent.builder()
                .id(UUID.randomUUID()).correlationId(UUID.randomUUID()).occurredAt(now())
                .collabId(collabId).userId(requesterId).declinedBy(declinedBy).collabMemberStatus("DECLINED")
                .role("MEMBER").memberCreatedAt(now())
                .build();
    }

    public static CollabJoinRequestDeletedEvent requestDeleted(UUID collabId, UUID requesterId) {
        return CollabJoinRequestDeletedEvent.builder()
                .id(UUID.randomUUID()).correlationId(UUID.randomUUID()).occurredAt(now())
                .collabId(collabId).userId(requesterId).deletedBy(requesterId).collabMemberStatus("PENDING")
                .role("MEMBER").memberCreatedAt(now())
                .build();
    }

    private static List<PostMediaEventPayload> media() {
        return List.of(
                PostMediaEventPayload.builder().id(UUID.randomUUID()).url("https://blob.example/posts/second.mp4")
                        .thumbnailUrl("https://blob.example/posts/second-thumb.jpg").mediaType("VIDEO").duration(12)
                        .taggedUsers(Set.of()).order(1).build(),
                PostMediaEventPayload.builder().id(UUID.randomUUID()).url("https://blob.example/posts/first.mp4")
                        .thumbnailUrl(COVER_THUMBNAIL).mediaType("VIDEO").duration(8)
                        .taggedUsers(Set.of()).order(0).build()
        );
    }

    private static Instant now() {
        return Instant.now().truncatedTo(ChronoUnit.MICROS);
    }
}
