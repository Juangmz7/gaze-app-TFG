package com.app.notificationservice.user.infrastructure.repository;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import com.app.notificationservice.user.application.repository.UserReadModelRepository;
import com.app.notificationservice.user.domain.model.UserAccountStatus;
import com.app.notificationservice.user.domain.model.UserSnapshot;

@Repository
@RequiredArgsConstructor
public class UserReadModelRepositoryImpl implements UserReadModelRepository {

    private final UserReadModelJpaRepository userReadModelJpaRepository;

    @Override
    public boolean register(UserSnapshot user) {
        return userReadModelJpaRepository.register(
                user.userId(),
                user.username(),
                UserAccountStatus.ACCEPTED.name(),
                user.version(),
                UserAccountStatus.DELETED.name()
        ) > 0;
    }

    @Override
    public boolean update(UserSnapshot user) {
        return userReadModelJpaRepository.update(
                user.userId(),
                user.username(),
                user.pictureUrl(),
                user.accountStatus(),
                UserAccountStatus.ACCEPTED.name(),
                user.version(),
                UserAccountStatus.DELETED.name()
        ) > 0;
    }

    @Override
    public void markDeleted(UUID userId, Instant occurredAt) {
        userReadModelJpaRepository.markDeleted(
                userId, occurredAt.truncatedTo(ChronoUnit.MICROS), UserAccountStatus.DELETED.name());
    }

    @Override
    public Optional<UserAccountStatus> findAccountStatus(UUID userId) {
        return userReadModelJpaRepository.findAccountStatus(userId).map(UserAccountStatus::fromValue);
    }
}
