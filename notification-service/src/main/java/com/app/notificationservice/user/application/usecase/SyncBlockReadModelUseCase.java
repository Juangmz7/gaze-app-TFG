package com.app.notificationservice.user.application.usecase;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.app.notificationservice.user.application.commands.BlockUserCommand;
import com.app.notificationservice.user.application.commands.UnblockUserCommand;
import com.app.notificationservice.user.application.repository.BlockReadModelRepository;

@Slf4j
@Service
@RequiredArgsConstructor
public class SyncBlockReadModelUseCase {

    private final BlockReadModelRepository blockReadModelRepository;

    @Transactional
    public void block(BlockUserCommand command) {
        var inserted = blockReadModelRepository.insertIfAbsent(
                command.blockerId(), command.blockedId(), command.occurredAt());
        log.info("Block {} -> {} {}, event: {}, correlationId: {}", command.blockerId(), command.blockedId(),
                inserted ? "stored" : "already stored", command.eventId(), command.correlationId());
    }

    @Transactional
    public void unblock(UnblockUserCommand command) {
        var deleted = blockReadModelRepository.delete(command.blockerId(), command.blockedId());
        log.info("Block {} -> {} {}, event: {}, correlationId: {}", command.blockerId(), command.blockedId(),
                deleted ? "removed" : "was not stored", command.eventId(), command.correlationId());
    }
}
