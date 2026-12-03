package com.app.notificationservice.notification.domain.model;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import com.app.notificationservice.notification.domain.enums.NotificationType;
import com.app.notificationservice.notification.domain.exception.InvalidNotificationException;
import com.app.notificationservice.notification.domain.model.valueobj.ActorId;
import com.app.notificationservice.notification.domain.model.valueobj.GroupKey;
import com.app.notificationservice.notification.domain.model.valueobj.NotificationId;
import com.app.notificationservice.notification.domain.model.valueobj.NotificationTarget;
import com.app.notificationservice.notification.domain.model.valueobj.RecipientId;
import com.app.notificationservice.notification.domain.model.valueobj.SourceEventId;

public final class Notification {

    private final NotificationId id;
    private final SourceEventId sourceEventId;
    private final RecipientId recipientId;
    private final ActorId actorId;
    private final NotificationType type;
    private final NotificationTarget target;
    private final Instant createdAt;
    private final GroupKey groupKey;

    private Notification(
            SourceEventId sourceEventId,
            RecipientId recipientId,
            ActorId actorId,
            NotificationType type,
            NotificationTarget target,
            Instant createdAt) {
        this.id = NotificationId.generate();
        this.sourceEventId = require(sourceEventId, "source event id");
        this.recipientId = require(recipientId, "recipient id");
        this.actorId = require(actorId, "actor id");
        this.type = type;
        this.target = target;
        this.createdAt = require(createdAt, "createdAt").truncatedTo(ChronoUnit.MICROS);
        this.groupKey = GroupKey.of(type, id, target, this.createdAt);
    }

    /** Builds a notification of any type through its factory; ids the type does not use must be null. */
    public static Notification create(
            NotificationType type,
            SourceEventId sourceEventId,
            RecipientId recipientId,
            ActorId actorId,
            NotificationTarget target,
            Instant createdAt) {
        require(type, "type");
        require(target, "target");

        var notification = switch (type) {
            case FOLLOW -> follow(sourceEventId, recipientId, actorId, createdAt);
            case POST_LIKE -> postLike(sourceEventId, recipientId, actorId, target.postId(), createdAt);
            case POST_COMMENT -> postComment(
                    sourceEventId, recipientId, actorId, target.postId(), target.commentId(), createdAt);
            case COMMENT_REPLY -> commentReply(sourceEventId, recipientId, actorId, target.postId(),
                    target.commentId(), target.repliedCommentId(), createdAt);
            case COMMENT_LIKE -> commentLike(
                    sourceEventId, recipientId, actorId, target.postId(), target.commentId(), createdAt);
            case POST_SHARE -> postShare(sourceEventId, recipientId, actorId, target.postId(), createdAt);
            case COLLAB_REQUEST -> collabRequest(sourceEventId, recipientId, actorId, target.collabId(), createdAt);
            case COLLAB_REQUEST_ACCEPTED -> collabRequestAccepted(
                    sourceEventId, recipientId, actorId, target.collabId(), createdAt);
            case COLLAB_REQUEST_DECLINED -> collabRequestDeclined(
                    sourceEventId, recipientId, actorId, target.collabId(), createdAt);
        };
        if (!notification.target.equals(target)) {
            throw new InvalidNotificationException(String.format(
                    "A %s notification does not take the target %s", type, target));
        }
        return notification;
    }

    public static Notification follow(
            SourceEventId sourceEventId, RecipientId recipientId, ActorId actorId, Instant createdAt) {
        return new Notification(sourceEventId, recipientId, actorId, NotificationType.FOLLOW,
                NotificationTarget.none(), createdAt);
    }

    public static Notification postLike(
            SourceEventId sourceEventId, RecipientId recipientId, ActorId actorId, UUID postId, Instant createdAt) {
        return new Notification(sourceEventId, recipientId, actorId, NotificationType.POST_LIKE,
                NotificationTarget.post(require(postId, "postId")), createdAt);
    }

    public static Notification postComment(
            SourceEventId sourceEventId,
            RecipientId recipientId,
            ActorId actorId,
            UUID postId,
            UUID commentId,
            Instant createdAt) {
        return new Notification(sourceEventId, recipientId, actorId, NotificationType.POST_COMMENT,
                NotificationTarget.comment(require(postId, "postId"), require(commentId, "commentId")), createdAt);
    }

    public static Notification commentReply(
            SourceEventId sourceEventId,
            RecipientId recipientId,
            ActorId actorId,
            UUID postId,
            UUID replyCommentId,
            UUID repliedCommentId,
            Instant createdAt) {
        return new Notification(sourceEventId, recipientId, actorId, NotificationType.COMMENT_REPLY,
                NotificationTarget.reply(require(postId, "postId"), require(replyCommentId, "commentId"),
                        require(repliedCommentId, "repliedCommentId")),
                createdAt);
    }

    public static Notification commentLike(
            SourceEventId sourceEventId,
            RecipientId recipientId,
            ActorId actorId,
            UUID postId,
            UUID commentId,
            Instant createdAt) {
        return new Notification(sourceEventId, recipientId, actorId, NotificationType.COMMENT_LIKE,
                NotificationTarget.comment(require(postId, "postId"), require(commentId, "commentId")), createdAt);
    }

    public static Notification postShare(
            SourceEventId sourceEventId, RecipientId recipientId, ActorId actorId, UUID postId, Instant createdAt) {
        return new Notification(sourceEventId, recipientId, actorId, NotificationType.POST_SHARE,
                NotificationTarget.post(require(postId, "postId")), createdAt);
    }

    public static Notification collabRequest(
            SourceEventId sourceEventId, RecipientId recipientId, ActorId actorId, UUID collabId, Instant createdAt) {
        return new Notification(sourceEventId, recipientId, actorId, NotificationType.COLLAB_REQUEST,
                NotificationTarget.collab(require(collabId, "collabId")), createdAt);
    }

    public static Notification collabRequestAccepted(
            SourceEventId sourceEventId, RecipientId recipientId, ActorId actorId, UUID collabId, Instant createdAt) {
        return new Notification(sourceEventId, recipientId, actorId, NotificationType.COLLAB_REQUEST_ACCEPTED,
                NotificationTarget.collab(require(collabId, "collabId")), createdAt);
    }

    public static Notification collabRequestDeclined(
            SourceEventId sourceEventId, RecipientId recipientId, ActorId actorId, UUID collabId, Instant createdAt) {
        return new Notification(sourceEventId, recipientId, actorId, NotificationType.COLLAB_REQUEST_DECLINED,
                NotificationTarget.collab(require(collabId, "collabId")), createdAt);
    }

    /**
     * Deduplication key, unique per recipient: the same actor doing the same thing to the same target
     * (a re-delivered or re-done action) never yields a second notification.
     */
    public String dedupKey() {
        return String.format("%s:%s:%s:%s:%s",
                type, actorId.value(), target.postId(), target.commentId(), target.collabId());
    }

    public NotificationId id() {
        return id;
    }

    public SourceEventId sourceEventId() {
        return sourceEventId;
    }

    public RecipientId recipientId() {
        return recipientId;
    }

    public ActorId actorId() {
        return actorId;
    }

    public NotificationType type() {
        return type;
    }

    public NotificationTarget target() {
        return target;
    }

    public Instant createdAt() {
        return createdAt;
    }

    /** The inbox item this notification is aggregated into, together with its recipient and type. */
    public GroupKey groupKey() {
        return groupKey;
    }

    private static <T> T require(T value, String name) {
        if (value == null) {
            throw new InvalidNotificationException(String.format("Notification %s must not be null", name));
        }
        return value;
    }
}
