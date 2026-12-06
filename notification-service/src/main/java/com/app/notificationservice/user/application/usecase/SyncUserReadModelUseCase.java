package com.app.notificationservice.user.application.usecase;

import java.util.UUID;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.app.notificationservice.user.application.commands.DeleteUserCommand;
import com.app.notificationservice.user.application.commands.RegisterUserCommand;
import com.app.notificationservice.user.application.commands.UpdateUserCommand;
import com.app.notificationservice.user.application.repository.UserReadModelRepository;
import com.app.notificationservice.user.domain.model.UserAccountStatus;
import com.app.notificationservice.user.domain.model.UserSnapshot;

@Slf4j
@Service
@RequiredArgsConstructor
public class SyncUserReadModelUseCase {

    private final UserReadModelRepository userReadModelRepository;

    @Transactional
    public void register(RegisterUserCommand command) {
        var applied = userReadModelRepository.register(new UserSnapshot(
                command.userId(), command.username(), null, UserAccountStatus.ACCEPTED.name(), command.occurredAt()));
        logOutcome("registered", command.userId(), applied, command.eventId(), command.correlationId());
    }

    @Transactional
    public void update(UpdateUserCommand command) {
        var applied = userReadModelRepository.update(new UserSnapshot(
                command.userId(), command.username(), command.pictureUrl(), command.accountStatus(),
                command.occurredAt()));
        logOutcome("updated", command.userId(), applied, command.eventId(), command.correlationId());
    }

    @Transactional
    public void delete(DeleteUserCommand command) {
        userReadModelRepository.markDeleted(command.userId(), command.occurredAt());
        log.info("User {} marked as deleted in the read model, event: {}, correlationId: {}",
                command.userId(), command.eventId(), command.correlationId());
    }

    private void logOutcome(String action, UUID userId, boolean applied, UUID eventId, UUID correlationId) {
        if (applied) {
            log.info("User {} {} in the read model, event: {}, correlationId: {}",
                    userId, action, eventId, correlationId);
        } else {
            log.info("Skipping user {} {} event {}: the read model holds newer state or the user is deleted, "
                    + "correlationId: {}", userId, action, eventId, correlationId);
        }
    }
}
