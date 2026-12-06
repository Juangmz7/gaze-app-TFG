package com.app.notificationservice.content.infrastructure.repository;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import com.app.notificationservice.content.application.repository.CommentReadModelRepository;
import com.app.notificationservice.content.domain.model.CommentReadModel;
import com.app.notificationservice.content.domain.model.CommentSnapshot;
import com.app.notificationservice.content.infrastructure.mapper.ContentReadModelMapper;

@Repository
@RequiredArgsConstructor
public class CommentReadModelRepositoryImpl implements CommentReadModelRepository {

    private final CommentReadModelJpaRepository commentReadModelJpaRepository;
    private final ContentReadModelMapper contentReadModelMapper;

    @Override
    public boolean upsert(CommentSnapshot comment) {
        return commentReadModelJpaRepository.upsert(
                comment.commentId(),
                comment.postId(),
                comment.authorId(),
                comment.replyTo(),
                comment.preview(),
                comment.version()
        ) > 0;
    }

    @Override
    public void markDeleted(UUID commentId, UUID postId, UUID authorId, Instant occurredAt) {
        commentReadModelJpaRepository.markDeleted(
                commentId, postId, authorId, occurredAt.truncatedTo(ChronoUnit.MICROS));
    }

    @Override
    public Optional<CommentReadModel> findById(UUID commentId) {
        return commentReadModelJpaRepository.findById(commentId).map(contentReadModelMapper::toDomain);
    }
}
