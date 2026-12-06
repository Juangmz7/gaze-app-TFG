package com.app.notificationservice.notification.application.usecase;

import java.util.UUID;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.app.notificationservice.content.application.repository.CommentReadModelRepository;
import com.app.notificationservice.content.application.repository.PostReadModelRepository;
import com.app.notificationservice.content.domain.model.CommentReadModel;
import com.app.notificationservice.content.domain.model.PostReadModel;
import com.app.notificationservice.notification.application.commands.CreateCommentNotificationsCommand;
import com.app.notificationservice.notification.application.commands.CreateNotificationCommand;
import com.app.notificationservice.notification.domain.enums.NotificationType;
import com.app.notificationservice.notification.domain.exception.ProjectionNotReadyException;
import com.app.notificationservice.notification.domain.model.valueobj.NotificationTarget;

/**
 * A new comment notifies the post owner (POST_COMMENT) and, for a reply, the author of the replied
 * comment (COMMENT_REPLY). The post owner gets no POST_COMMENT for a reply to their own comment: the
 * reply notification already covers it. Nothing is created when the comment itself or its post is
 * already deleted: their cleanups have run, so such rows would never be removed.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CreateCommentNotificationsUseCase {

    private final PostReadModelRepository postReadModelRepository;
    private final CommentReadModelRepository commentReadModelRepository;
    private final CreateNotificationUseCase createNotificationUseCase;

    @Transactional
    public void create(CreateCommentNotificationsCommand command) {
        if (resolveComment(command).deleted()) {
            log.info("Skipping notifications of comment {}: the comment is deleted (target deleted), event: {}, "
                    + "correlationId: {}", command.commentId(), command.eventId(), command.correlationId());
            return;
        }
        var post = resolvePost(command);
        if (post.deleted()) {
            log.info("Skipping notifications of comment {}: post {} is deleted (target deleted), event: {}, "
                    + "correlationId: {}", command.commentId(), post.postId(), command.eventId(),
                    command.correlationId());
            return;
        }
        var repliedComment = command.replyTo() == null ? null : resolveRepliedComment(command);

        if (repliedComment != null) {
            notifyRepliedAuthor(command, repliedComment);
        }
        notifyPostOwner(command, post, repliedComment == null ? null : repliedComment.authorId());
    }

    private void notifyRepliedAuthor(CreateCommentNotificationsCommand command, CommentReadModel repliedComment) {
        if (repliedComment.deleted()) {
            log.info("Skipping COMMENT_REPLY notification: replied comment {} is deleted (target deleted), "
                    + "event: {}, correlationId: {}", repliedComment.commentId(), command.eventId(),
                    command.correlationId());
            return;
        }
        createNotificationUseCase.create(toCreateCommand(
                command, NotificationType.COMMENT_REPLY, repliedComment.authorId()));
    }

    private void notifyPostOwner(CreateCommentNotificationsCommand command, PostReadModel post, UUID repliedAuthorId) {
        if (post.ownerId().equals(repliedAuthorId)) {
            log.info("Skipping POST_COMMENT notification: post owner {} is the replied author and gets the "
                    + "COMMENT_REPLY (duplicate), event: {}, correlationId: {}", post.ownerId(), command.eventId(),
                    command.correlationId());
            return;
        }
        createNotificationUseCase.create(toCreateCommand(command, NotificationType.POST_COMMENT, post.ownerId()));
    }

    private CreateNotificationCommand toCreateCommand(
            CreateCommentNotificationsCommand command, NotificationType type, UUID recipientId) {
        return new CreateNotificationCommand(
                command.eventId(),
                command.correlationId(),
                command.occurredAt(),
                type,
                recipientId,
                command.authorId(),
                type == NotificationType.COMMENT_REPLY
                        ? NotificationTarget.reply(command.postId(), command.commentId(), command.replyTo())
                        : NotificationTarget.comment(command.postId(), command.commentId())
        );
    }

    private CommentReadModel resolveComment(CreateCommentNotificationsCommand command) {
        return commentReadModelRepository.findById(command.commentId()).orElseThrow(() -> {
            log.info("Comment {} not in the read model yet, its notifications will be retried, event: {}, "
                    + "correlationId: {}", command.commentId(), command.eventId(), command.correlationId());
            return new ProjectionNotReadyException("comment", command.commentId());
        });
    }

    private PostReadModel resolvePost(CreateCommentNotificationsCommand command) {
        return postReadModelRepository.findById(command.postId()).orElseThrow(() -> {
            log.info("Post {} not in the read model yet, comment {} notifications will be retried, event: {}, "
                    + "correlationId: {}", command.postId(), command.commentId(), command.eventId(),
                    command.correlationId());
            return new ProjectionNotReadyException("post", command.postId());
        });
    }

    private CommentReadModel resolveRepliedComment(CreateCommentNotificationsCommand command) {
        return commentReadModelRepository.findById(command.replyTo()).orElseThrow(() -> {
            log.info("Comment {} not in the read model yet, reply {} notifications will be retried, event: {}, "
                    + "correlationId: {}", command.replyTo(), command.commentId(), command.eventId(),
                    command.correlationId());
            return new ProjectionNotReadyException("comment", command.replyTo());
        });
    }
}
