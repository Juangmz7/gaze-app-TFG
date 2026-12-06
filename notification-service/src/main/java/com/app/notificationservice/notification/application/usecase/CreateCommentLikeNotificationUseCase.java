package com.app.notificationservice.notification.application.usecase;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.app.notificationservice.content.application.repository.CommentReadModelRepository;
import com.app.notificationservice.content.application.repository.PostReadModelRepository;
import com.app.notificationservice.content.domain.model.CommentReadModel;
import com.app.notificationservice.content.domain.model.PostReadModel;
import com.app.notificationservice.notification.application.commands.CreateCommentLikeNotificationCommand;
import com.app.notificationservice.notification.application.commands.CreateNotificationCommand;
import com.app.notificationservice.notification.domain.enums.NotificationType;
import com.app.notificationservice.notification.domain.exception.ProjectionNotReadyException;
import com.app.notificationservice.notification.domain.model.valueobj.NotificationTarget;

@Slf4j
@Service
@RequiredArgsConstructor
public class CreateCommentLikeNotificationUseCase {

    private final CommentReadModelRepository commentReadModelRepository;
    private final PostReadModelRepository postReadModelRepository;
    private final CreateNotificationUseCase createNotificationUseCase;

    @Transactional
    public boolean create(CreateCommentLikeNotificationCommand command) {
        var comment = resolveComment(command);
        if (comment.deleted()) {
            log.info("Skipping COMMENT_LIKE notification: comment {} is deleted (target deleted), event: {}, "
                    + "correlationId: {}", command.commentId(), command.eventId(), command.correlationId());
            return false;
        }
        if (isPostDeleted(comment)) {
            log.info("Skipping COMMENT_LIKE notification: post {} of comment {} is deleted (target deleted), "
                    + "event: {}, correlationId: {}", comment.postId(), command.commentId(), command.eventId(),
                    command.correlationId());
            return false;
        }

        return createNotificationUseCase.create(new CreateNotificationCommand(
                command.eventId(),
                command.correlationId(),
                command.occurredAt(),
                NotificationType.COMMENT_LIKE,
                comment.authorId(),
                command.likerId(),
                NotificationTarget.comment(comment.postId(), command.commentId())
        ));
    }

    /** A missing post row is not a reason to retry: the comment row already proves the post existed. */
    private boolean isPostDeleted(CommentReadModel comment) {
        return postReadModelRepository.findById(comment.postId()).map(PostReadModel::deleted).orElse(false);
    }

    private CommentReadModel resolveComment(CreateCommentLikeNotificationCommand command) {
        return commentReadModelRepository.findById(command.commentId()).orElseThrow(() -> {
            log.info("Comment {} not in the read model yet, COMMENT_LIKE will be retried, event: {}, "
                    + "correlationId: {}", command.commentId(), command.eventId(), command.correlationId());
            return new ProjectionNotReadyException("comment", command.commentId());
        });
    }
}
