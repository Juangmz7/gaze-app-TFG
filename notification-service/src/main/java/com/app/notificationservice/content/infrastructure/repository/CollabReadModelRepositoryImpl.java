package com.app.notificationservice.content.infrastructure.repository;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import com.app.notificationservice.content.application.repository.CollabReadModelRepository;
import com.app.notificationservice.content.domain.model.CollabReadModel;
import com.app.notificationservice.content.domain.model.CollabSnapshot;
import com.app.notificationservice.content.infrastructure.mapper.ContentReadModelMapper;

@Repository
@RequiredArgsConstructor
public class CollabReadModelRepositoryImpl implements CollabReadModelRepository {

    private final CollabReadModelJpaRepository collabReadModelJpaRepository;
    private final ContentReadModelMapper contentReadModelMapper;

    @Override
    public boolean upsert(CollabSnapshot collab) {
        return collabReadModelJpaRepository.upsert(
                collab.collabId(), collab.ownerId(), collab.title(), collab.status(), collab.version()) > 0;
    }

    @Override
    public void markDeleted(UUID collabId, Instant occurredAt) {
        collabReadModelJpaRepository.markDeleted(collabId, occurredAt.truncatedTo(ChronoUnit.MICROS));
    }

    @Override
    public Optional<CollabReadModel> findById(UUID collabId) {
        return collabReadModelJpaRepository.findById(collabId).map(contentReadModelMapper::toDomain);
    }
}
