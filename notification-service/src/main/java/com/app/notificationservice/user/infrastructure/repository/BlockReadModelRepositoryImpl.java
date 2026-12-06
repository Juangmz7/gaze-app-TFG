package com.app.notificationservice.user.infrastructure.repository;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import com.app.notificationservice.user.application.repository.BlockReadModelRepository;

@Repository
@RequiredArgsConstructor
public class BlockReadModelRepositoryImpl implements BlockReadModelRepository {

    private final BlockReadModelJpaRepository blockReadModelJpaRepository;

    @Override
    public boolean insertIfAbsent(UUID blockerId, UUID blockedId, Instant createdAt) {
        return blockReadModelJpaRepository.insertIfAbsent(
                blockerId, blockedId, createdAt.truncatedTo(ChronoUnit.MICROS)) > 0;
    }

    @Override
    public boolean delete(UUID blockerId, UUID blockedId) {
        return blockReadModelJpaRepository.deleteBlock(blockerId, blockedId) > 0;
    }

    @Override
    public boolean existsBetween(UUID userId, UUID otherUserId) {
        return blockReadModelJpaRepository.existsBetween(userId, otherUserId);
    }
}
