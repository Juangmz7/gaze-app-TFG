package com.app.notificationservice.content.infrastructure.repository;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import com.app.notificationservice.content.application.repository.PostReadModelRepository;
import com.app.notificationservice.content.domain.model.PostReadModel;
import com.app.notificationservice.content.domain.model.PostSnapshot;
import com.app.notificationservice.content.infrastructure.mapper.ContentReadModelMapper;

@Repository
@RequiredArgsConstructor
public class PostReadModelRepositoryImpl implements PostReadModelRepository {

    private final PostReadModelJpaRepository postReadModelJpaRepository;
    private final ContentReadModelMapper contentReadModelMapper;

    @Override
    public boolean upsert(PostSnapshot post) {
        return postReadModelJpaRepository.upsert(
                post.postId(), post.ownerId(), post.caption(), post.coverThumbnailUrl(), post.version()) > 0;
    }

    @Override
    public void markDeleted(UUID postId, UUID ownerId, Instant occurredAt) {
        postReadModelJpaRepository.markDeleted(postId, ownerId, occurredAt.truncatedTo(ChronoUnit.MICROS));
    }

    @Override
    public Optional<PostReadModel> findById(UUID postId) {
        return postReadModelJpaRepository.findById(postId).map(contentReadModelMapper::toDomain);
    }
}
