package com.app.notificationservice.content.application.usecase;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.app.notificationservice.content.application.commands.DeleteCommentCommand;
import com.app.notificationservice.content.application.commands.SyncCommentCommand;
import com.app.notificationservice.content.application.repository.CommentReadModelRepository;
import com.app.notificationservice.content.domain.model.CommentSnapshot;

@Slf4j
@Service
@RequiredArgsConstructor
public class SyncCommentReadModelUseCase {

    private final CommentReadModelRepository commentReadModelRepository;

    @Transactional
    public void sync(SyncCommentCommand command) {
        var applied = commentReadModelRepository.upsert(CommentSnapshot.of(
                command.commentId(), command.postId(), command.authorId(), command.replyTo(), command.content(),
                command.version()));
        if (applied) {
            log.info("Comment {} synced in the read model, event: {}, correlationId: {}",
                    command.commentId(), command.eventId(), command.correlationId());
        } else {
            log.info("Skipping comment {} event {}: the read model holds newer state or the comment is deleted, "
                    + "correlationId: {}", command.commentId(), command.eventId(), command.correlationId());
        }
    }

    @Transactional
    public void delete(DeleteCommentCommand command) {
        commentReadModelRepository.markDeleted(
                command.commentId(), command.postId(), command.authorId(), command.occurredAt());
        log.info("Comment {} marked as deleted in the read model, event: {}, correlationId: {}",
                command.commentId(), command.eventId(), command.correlationId());
    }
}
