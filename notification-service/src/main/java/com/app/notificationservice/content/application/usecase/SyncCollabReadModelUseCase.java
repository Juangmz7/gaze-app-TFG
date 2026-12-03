package com.app.notificationservice.content.application.usecase;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.app.notificationservice.content.application.commands.DeleteCollabCommand;
import com.app.notificationservice.content.application.commands.SyncCollabCommand;
import com.app.notificationservice.content.application.repository.CollabReadModelRepository;
import com.app.notificationservice.content.domain.model.CollabSnapshot;

@Slf4j
@Service
@RequiredArgsConstructor
public class SyncCollabReadModelUseCase {

    private final CollabReadModelRepository collabReadModelRepository;

    @Transactional
    public void sync(SyncCollabCommand command) {
        var applied = collabReadModelRepository.upsert(new CollabSnapshot(
                command.collabId(), command.ownerId(), command.title(), command.status(), command.occurredAt()));
        if (applied) {
            log.info("Collab {} synced in the read model, event: {}, correlationId: {}",
                    command.collabId(), command.eventId(), command.correlationId());
        } else {
            log.info("Skipping collab {} event {}: the read model holds newer state or the collab is deleted, "
                    + "correlationId: {}", command.collabId(), command.eventId(), command.correlationId());
        }
    }

    @Transactional
    public void delete(DeleteCollabCommand command) {
        collabReadModelRepository.markDeleted(command.collabId(), command.occurredAt());
        log.info("Collab {} marked as deleted in the read model, event: {}, correlationId: {}",
                command.collabId(), command.eventId(), command.correlationId());
    }
}
