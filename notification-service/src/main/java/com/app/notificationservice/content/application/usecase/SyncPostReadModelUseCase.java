package com.app.notificationservice.content.application.usecase;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.app.notificationservice.content.application.commands.DeletePostCommand;
import com.app.notificationservice.content.application.commands.SyncPostCommand;
import com.app.notificationservice.content.application.repository.PostReadModelRepository;
import com.app.notificationservice.content.domain.model.PostSnapshot;

@Slf4j
@Service
@RequiredArgsConstructor
public class SyncPostReadModelUseCase {

    private final PostReadModelRepository postReadModelRepository;

    @Transactional
    public void sync(SyncPostCommand command) {
        var applied = postReadModelRepository.upsert(PostSnapshot.of(
                command.postId(), command.ownerId(), command.caption(), command.media(), command.occurredAt()));
        if (applied) {
            log.info("Post {} synced in the read model, event: {}, correlationId: {}",
                    command.postId(), command.eventId(), command.correlationId());
        } else {
            log.info("Skipping post {} event {}: the read model holds newer state or the post is deleted, "
                    + "correlationId: {}", command.postId(), command.eventId(), command.correlationId());
        }
    }

    @Transactional
    public void delete(DeletePostCommand command) {
        postReadModelRepository.markDeleted(command.postId(), command.ownerId(), command.occurredAt());
        log.info("Post {} marked as deleted in the read model, event: {}, correlationId: {}",
                command.postId(), command.eventId(), command.correlationId());
    }
}
